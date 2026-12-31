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
}
