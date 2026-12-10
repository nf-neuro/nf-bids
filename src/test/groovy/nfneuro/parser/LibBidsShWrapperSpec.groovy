/* groovylint-disable all */
package nfneuro.plugin.parser

import nextflow.Session
import nfneuro.plugin.model.BidsDataset
import spock.lang.Specification
import spock.lang.TempDir
import java.nio.file.Files
import java.nio.file.Path

class LibBidsShWrapperSpec extends Specification {

    @TempDir
    Path tempDir

    private static String bundledLibBidsPath() {
        File script = new File('libBIDS.sh/libBIDS.sh')
        assert script.exists() : "Bundled libBIDS.sh submodule not initialized at ${script.absolutePath}"
        return script.absolutePath
    }

    private Path createSampleDataset(String name = 'ds-sample') {
        Path root = tempDir.resolve(name)
        Files.createDirectories(root.resolve('sub-01/anat'))
        Files.createDirectories(root.resolve('derivatives/fmriprep/sub-01/anat'))
        Files.createDirectories(root.resolve('docs'))
        Files.createDirectories(root.resolve('sourcedata/sub-01/anat'))

        root.resolve('dataset_description.json').toFile().text = '{"Name": "Sample", "BIDSVersion": "1.10.0"}'
        root.resolve('.bidsignore').toFile().text = '*_T2w.*\n'
        root.resolve('sub-01/anat/sub-01_T1w.nii.gz').toFile().text = ''
        root.resolve('sub-01/anat/sub-01_T1w.json').toFile().text = '{}'
        root.resolve('sub-01/anat/sub-01_T2w.nii.gz').toFile().text = ''
        root.resolve('derivatives/fmriprep/sub-01/anat/sub-01_from-T1w_to-MNI152_mode-image_xfm.h5').toFile().text = ''
        root.resolve('docs/sub-01_T1w.nii.gz').toFile().text = ''
        root.resolve('sourcedata/sub-01/anat/sub-01_T1w.nii.gz').toFile().text = ''
        return root
    }

    def 'parseBidsToTable honors bidsignore and default ignores by default and supports opt-out flags'() {
        given:
        Path dataset = createSampleDataset()
        def wrapper = new LibBidsShWrapper()
        String script = bundledLibBidsPath()

        when:
        File defaultTsv = wrapper.parseBidsToTable(dataset.toString(), script, true, true)
        File noDefaultIgnoresTsv = wrapper.parseBidsToTable(dataset.toString(), script, true, false)
        File noBidsignoreTsv = wrapper.parseBidsToTable(dataset.toString(), script, false, true)

        then:
        defaultTsv.text.contains('sub-01_T1w.nii.gz')
        defaultTsv.text.contains('sub-01_from-T1w_to-MNI152_mode-image_xfm.h5')
        !defaultTsv.text.contains('sub-01_T2w.nii.gz')
        !defaultTsv.text.contains('/docs/')
        !defaultTsv.text.contains('/sourcedata/')

        and: 'disabling default ignores includes docs/ and sourcedata/ while still honoring .bidsignore'
        noDefaultIgnoresTsv.text.contains('/docs/')
        noDefaultIgnoresTsv.text.contains('/sourcedata/')
        !noDefaultIgnoresTsv.text.contains('sub-01_T2w.nii.gz')

        and: 'disabling bidsignore includes ignored files'
        noBidsignoreTsv.text.contains('sub-01_T2w.nii.gz')

        cleanup:
        defaultTsv?.delete()
        noDefaultIgnoresTsv?.delete()
        noBidsignoreTsv?.delete()
    }

    def 'parseBidsToTable handles dataset directory starting with hyphen'() {
        given:
        Path dataset = createSampleDataset('-dash-dataset')
        def wrapper = new LibBidsShWrapper()

        when:
        File tsv = wrapper.parseBidsToTable(dataset.toString(), bundledLibBidsPath(), true, true)

        then:
        tsv.exists()
        tsv.text.contains('sub-01_T1w.nii.gz')

        cleanup:
        tsv?.delete()
    }

    def 'parseBidsToTable rejects dangerous shell metacharacters'() {
        given:
        def wrapper = new LibBidsShWrapper()

        when:
        wrapper.parseBidsToTable('/tmp/bids;rm -rf /', bundledLibBidsPath())

        then:
        thrown(IllegalArgumentException)
    }

    def 'validateLibBidsScript verifies bundled libBIDS.sh v4.0 and rejects unrelated scripts'() {
        given:
        def wrapper = new LibBidsShWrapper()
        File fake = tempDir.resolve('not_libbids.sh').toFile()
        fake.text = '#!/bin/bash\necho hello\n'

        expect:
        wrapper.validateLibBidsScript(bundledLibBidsPath())
        !wrapper.validateLibBidsScript(fake.absolutePath)
        !wrapper.validateLibBidsScript(tempDir.resolve('missing.sh').toString())
    }

    def 'BidsParser parses v4.0 derivative entities and cleans up temporary TSV'() {
        given:
        Path datasetDir = createSampleDataset()
        def parser = new BidsParser(Mock(Session))

        when:
        BidsDataset dataset = parser.parseToDataset(datasetDir.toString(), bundledLibBidsPath())
        def xfmFile = dataset.files.find { it.suffix == 'xfm' }

        then:
        dataset.files.any { it.suffix == 'T1w' && it.getEntityValue('sub') == '01' }
        xfmFile != null
        xfmFile.getEntityValue('from') == 'T1w'
        xfmFile.getEntityValue('to') == 'MNI152'
        xfmFile.getEntityValue('mode') == 'image'
        xfmFile.getExtensionType() == 'h5'
        xfmFile.getMetadata('derivatives') == 'fmriprep'
    }

    private Path createInheritanceDataset(String name = 'ds-inherit') {
        Path root = tempDir.resolve(name)
        Files.createDirectories(root.resolve('sub-01/func'))
        Files.createDirectories(root.resolve('sub-01/anat'))
        Files.createDirectories(root.resolve('derivatives/prep/sub-01/anat'))

        root.resolve('dataset_description.json').toFile().text = '{"Name": "Inherit", "BIDSVersion": "1.10.0"}'
        root.resolve('bold.json').toFile().text = '{"Manufacturer": "Siemens", "RepetitionTime": 2.5}'
        root.resolve('task-rest_bold.json').toFile().text = '{"TaskName": "rest", "RepetitionTime": 2.0}'
        root.resolve('sub-01/func/sub-01_task-rest_bold.nii.gz').toFile().text = ''
        root.resolve('sub-01/func/sub-01_task-rest_bold.json').toFile().text = '{"SliceTiming": [0.0, 0.5]}'
        root.resolve('sub-01/anat/sub-01_T1w.nii.gz').toFile().text = ''
        root.resolve('derivatives/prep/sub-01/anat/sub-01_T1w.nii.gz').toFile().text = ''
        root.resolve('derivatives/prep/sub-01/anat/sub-01_T1w.json').toFile().text = '{"SkullStripped": true}'
        return root
    }

    def 'parseBidsToTable links inherited JSON sidecars by default and supports bidsInheritance opt-out'() {
        given:
        Path dataset = createInheritanceDataset()
        def wrapper = new LibBidsShWrapper()
        String script = bundledLibBidsPath()

        when:
        File inheritedTsv = wrapper.parseBidsToTable(dataset.toString(), script, true, true, true)
        File unlinkedTsv = wrapper.parseBidsToTable(dataset.toString(), script, true, true, false)

        then: 'with inheritance enabled, json_path column is present and links the winning sidecar'
        inheritedTsv.readLines()[0].split('\t').contains('json_path')
        inheritedTsv.text.contains('sub-01_task-rest_bold.json')

        and: 'with inheritance disabled, no json_path column is emitted and .json files stay as separate rows'
        !unlinkedTsv.readLines()[0].split('\t').contains('json_path')
        unlinkedTsv.text.contains('task-rest_bold.json')

        cleanup:
        inheritedTsv?.delete()
        unlinkedTsv?.delete()
    }

    def 'resolveInheritedSidecars returns ordered root-to-leaf chains and respects derivative boundaries'() {
        given:
        Path dataset = createInheritanceDataset('ds-chains')
        def wrapper = new LibBidsShWrapper()
        String boldPath = dataset.resolve('sub-01/func/sub-01_task-rest_bold.nii.gz').toAbsolutePath().toString()
        String rawT1Path = dataset.resolve('sub-01/anat/sub-01_T1w.nii.gz').toAbsolutePath().toString()
        String derivT1Path = dataset.resolve('derivatives/prep/sub-01/anat/sub-01_T1w.nii.gz').toAbsolutePath().toString()

        when:
        Map<String, List<String>> chains = wrapper.resolveInheritedSidecars(
            dataset.toString(),
            [boldPath, rawT1Path, derivT1Path],
            bundledLibBidsPath()
        )

        then:
        chains[boldPath].collect { new File(it).name } == [
            'bold.json',
            'task-rest_bold.json',
            'sub-01_task-rest_bold.json'
        ]
        chains[rawT1Path] == []
        chains[derivT1Path].collect { new File(it).name } == ['sub-01_T1w.json']
    }

    def 'BidsParser populates inheritedSidecars when resolveSidecarChains is enabled'() {
        given:
        Path datasetDir = createInheritanceDataset('ds-parser-chains')
        def parser = new BidsParser(Mock(Session))

        when:
        BidsDataset withChains = parser.parseToDataset(
            datasetDir.toString(), bundledLibBidsPath(), true, true, true, true
        )
        BidsDataset withoutInheritance = parser.parseToDataset(
            datasetDir.toString(), bundledLibBidsPath(), true, true, false, false
        )
        def boldWithChains = withChains.files.find { it.suffix == 'bold' && it.isPrimaryFile() }
        def boldWithout = withoutInheritance.files.find { it.suffix == 'bold' && it.isPrimaryFile() }

        then:
        boldWithChains != null
        boldWithChains.sidecarPath.endsWith('sub-01_task-rest_bold.json')
        boldWithChains.inheritedSidecars.collect { new File(it).name } == [
            'bold.json',
            'task-rest_bold.json',
            'sub-01_task-rest_bold.json'
        ]
        boldWithout != null
        boldWithout.sidecarPath == null
        boldWithout.inheritedSidecars.isEmpty()
    }
}
