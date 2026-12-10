/* groovylint-disable all */
package nfneuro.plugin.channel

import groovyx.gpars.dataflow.DataflowQueue
import nextflow.Channel
import nextflow.Session
import nfneuro.plugin.parser.BidsParser
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Files
import java.nio.file.Path

/**
 * End-to-end unit tests for BIDS JSON Inheritance Principle support in BidsHandler.
 */
class BidsInheritanceSpec extends Specification {

    @TempDir
    Path tempDir

    private static String bundledLibBidsPath() {
        File script = new File('libBIDS.sh/libBIDS.sh')
        assert script.exists() : "Bundled libBIDS.sh submodule not initialized at ${script.absolutePath}"
        return script.absolutePath
    }

    private List<Map> runHandler(Path datasetDir, Path configPath, Map options = [:]) {
        DataflowQueue target = new DataflowQueue()
        Map opts = [libbids_sh: bundledLibBidsPath()] + options
        BidsHandler handler = new BidsHandler()
            .withConfig(configPath.toString())
            .withBidsDir(datasetDir.toString())
            .withOpts(opts)
            .withParser(new BidsParser(Mock(Session)))
            .withTarget(target)

        handler.perform(false)

        List<Map> emitted = []
        while (true) {
            def item = target.val
            if (item == Channel.STOP) {
                break
            }
            emitted << (item as Map)
        }
        return emitted
    }

    def 'resolves root-level inherited sidecar as Path when unpack_json_sidecar is false'() {
        given:
        Path dataset = tempDir.resolve('ds-root-only')
        Files.createDirectories(dataset.resolve('sub-01/func'))
        dataset.resolve('dataset_description.json').toFile().text = '{"Name": "RootOnly", "BIDSVersion": "1.10.0"}'
        dataset.resolve('task-rest_bold.json').toFile().text = '{"TaskName": "rest", "RepetitionTime": 2.0}'
        dataset.resolve('sub-01/func/sub-01_task-rest_bold.nii.gz').toFile().text = ''

        Path config = tempDir.resolve('config_bold.yaml')
        config.toFile().text = '''
            loop_over: [subject, session, run, task]
            bold:
              plain_set: {}
        '''.stripIndent()

        when:
        List<Map> results = runHandler(dataset, config)

        then:
        results.size() == 1
        results[0].bold.nii instanceof Path
        results[0].bold.json instanceof Path
        results[0].bold.json.fileName.toString() == 'task-rest_bold.json'
    }

    def 'merges root-to-leaf inherited sidecars into Map when unpack_json_sidecar is true'() {
        given:
        Path dataset = tempDir.resolve('ds-vfa')
        Files.createDirectories(dataset.resolve('sub-01/anat'))
        dataset.resolve('dataset_description.json').toFile().text = '{"Name": "VFA", "BIDSVersion": "1.10.0"}'
        dataset.resolve('VFA.json').toFile().text = '{"Manufacturer": "Siemens", "FlipAngle": 5, "MagneticFieldStrength": 3}'
        dataset.resolve('sub-01/anat/sub-01_flip-1_VFA.nii.gz').toFile().text = ''
        dataset.resolve('sub-01/anat/sub-01_flip-1_VFA.json').toFile().text = '{"FlipAngle": 3}'
        dataset.resolve('sub-01/anat/sub-01_flip-2_VFA.nii.gz').toFile().text = ''
        dataset.resolve('sub-01/anat/sub-01_flip-2_VFA.json').toFile().text = '{"FlipAngle": 20}'

        Path config = tempDir.resolve('config_vfa.yaml')
        config.toFile().text = '''
            loop_over: [subject, session, run, task]
            VFA:
              sequential_set:
                by_entity: flip
        '''.stripIndent()

        when:
        List<Map> results = runHandler(dataset, config, [unpack_json_sidecar: true])

        then:
        results.size() == 1
        results[0].VFA.json instanceof List
        results[0].VFA.json.size() == 2
        results[0].VFA.json[0] == [Manufacturer: 'Siemens', FlipAngle: 3, MagneticFieldStrength: 3]
        results[0].VFA.json[1] == [Manufacturer: 'Siemens', FlipAngle: 20, MagneticFieldStrength: 3]
    }

    def 'shared leaf sidecar preserves distinct inherited root metadata per primary file'() {
        given:
        Path dataset = tempDir.resolve('ds-shared-leaf')
        Files.createDirectories(dataset.resolve('sub-01/func'))
        dataset.resolve('dataset_description.json').toFile().text = '{"Name": "SharedLeaf", "BIDSVersion": "1.10.0"}'
        dataset.resolve('task-rest_bold.json').toFile().text = '{"TaskName": "rest", "RepetitionTime": 1.5}'
        dataset.resolve('task-motor_bold.json').toFile().text = '{"TaskName": "motor", "RepetitionTime": 2.5}'
        // Single subject-level leaf sidecar shared by both tasks
        dataset.resolve('sub-01/sub-01_bold.json').toFile().text = '{"Manufacturer": "Siemens"}'
        dataset.resolve('sub-01/func/sub-01_task-rest_bold.nii.gz').toFile().text = ''
        dataset.resolve('sub-01/func/sub-01_task-motor_bold.nii.gz').toFile().text = ''

        Path config = tempDir.resolve('config_shared.yaml')
        config.toFile().text = '''
            loop_over: [subject, session, run, task]
            bold:
              plain_set: {}
        '''.stripIndent()

        when:
        List<Map> results = runHandler(dataset, config, [unpack_json_sidecar: true])
        Map restItem = results.find { it.meta.task == 'task-rest' }
        Map motorItem = results.find { it.meta.task == 'task-motor' }

        then:
        results.size() == 2
        restItem != null
        motorItem != null
        restItem.bold.json == [TaskName: 'rest', RepetitionTime: 1.5, Manufacturer: 'Siemens']
        motorItem.bold.json == [TaskName: 'motor', RepetitionTime: 2.5, Manufacturer: 'Siemens']
    }

    def 'opt-out use_bids_inheritance false disables root inheritance and sidecar merging'() {
        given:
        Path dataset = tempDir.resolve('ds-optout')
        Files.createDirectories(dataset.resolve('sub-01/func'))
        Files.createDirectories(dataset.resolve('sub-01/anat'))
        dataset.resolve('dataset_description.json').toFile().text = '{"Name": "OptOut", "BIDSVersion": "1.10.0"}'
        dataset.resolve('task-rest_bold.json').toFile().text = '{"TaskName": "rest"}'
        dataset.resolve('sub-01/func/sub-01_task-rest_bold.nii.gz').toFile().text = ''
        dataset.resolve('T1w.json').toFile().text = '{"Manufacturer": "Siemens"}'
        dataset.resolve('sub-01/anat/sub-01_T1w.nii.gz').toFile().text = ''
        dataset.resolve('sub-01/anat/sub-01_T1w.json').toFile().text = '{"RepetitionTime": 2.3}'

        Path config = tempDir.resolve('config_optout.yaml')
        config.toFile().text = '''
            loop_over: [subject, session, run, task]
            bold:
              plain_set: {}
            T1w:
              plain_set: {}
        '''.stripIndent()

        when:
        List<Map> results = runHandler(dataset, config, [
            use_bids_inheritance: false,
            unpack_json_sidecar: true
        ])
        Map boldItem = results.find { it.containsKey('bold') }
        Map t1wItem = results.find { it.containsKey('T1w') }

        then:
        boldItem != null
        !boldItem.bold.containsKey('json')
        t1wItem != null
        t1wItem.T1w.json == [RepetitionTime: 2.3]
    }

    def 'derivative boundary isolates derivative sidecar from raw file with identical basename'() {
        given:
        Path dataset = tempDir.resolve('ds-deriv-boundary')
        Files.createDirectories(dataset.resolve('sub-01/anat'))
        Files.createDirectories(dataset.resolve('derivatives/pymp2rage/sub-01/anat'))
        dataset.resolve('dataset_description.json').toFile().text = '{"Name": "Deriv", "BIDSVersion": "1.10.0"}'
        dataset.resolve('sub-01/anat/sub-01_UNIT1.nii.gz').toFile().text = ''
        dataset.resolve('derivatives/pymp2rage/sub-01/anat/sub-01_UNIT1.nii.gz').toFile().text = ''
        dataset.resolve('derivatives/pymp2rage/sub-01/anat/sub-01_UNIT1.json').toFile().text = '{"EstimationSoftwareName": "pymp2rage"}'

        Path config = tempDir.resolve('config_unit1.yaml')
        config.toFile().text = '''
            loop_over: [subject, session, run, task]
            UNIT1:
              plain_set: {}
        '''.stripIndent()

        when:
        List<Map> results = runHandler(dataset, config)
        Map rawItem = results.find { !it.UNIT1.nii.toString().contains('derivatives') }
        Map derivItem = results.find { it.UNIT1.nii.toString().contains('derivatives') }

        then:
        results.size() == 2
        rawItem != null
        !rawItem.UNIT1.containsKey('json')
        derivItem != null
        derivItem.UNIT1.json instanceof Path
        derivItem.UNIT1.json.toString().contains('derivatives/pymp2rage')
    }

    def 'required json validation succeeds when sidecar is linked via BIDS inheritance'() {
        given:
        Path dataset = tempDir.resolve('ds-req-json')
        Files.createDirectories(dataset.resolve('sub-01/func'))
        dataset.resolve('dataset_description.json').toFile().text = '{"Name": "ReqJson", "BIDSVersion": "1.10.0"}'
        dataset.resolve('bold.json').toFile().text = '{"RepetitionTime": 2.0}'
        dataset.resolve('sub-01/func/sub-01_task-rest_bold.nii.gz').toFile().text = ''

        Path config = tempDir.resolve('config_req.yaml')
        config.toFile().text = '''
            loop_over: [subject, session, run, task]
            bold:
              plain_set: {}
              required: ["nii", "json"]
        '''.stripIndent()

        when:
        List<Map> results = runHandler(dataset, config)

        then:
        results.size() == 1
        results[0].bold.json instanceof Path
        results[0].bold.json.fileName.toString() == 'bold.json'
    }
}
