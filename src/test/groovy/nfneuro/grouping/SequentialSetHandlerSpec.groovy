/* groovylint-disable all */
package nfneuro.grouping

import nfneuro.plugin.grouping.SequentialSetHandler
import nfneuro.plugin.model.BidsChannelData
import nfneuro.plugin.model.BidsFile
import nfneuro.plugin.util.SuffixMapper
import spock.lang.Specification

/**
 * Unit tests for {@link SequentialSetHandler}.
 *
 * <p>Covers entity consumption and grouping for sequential sets: when the entity
 * used as the {@code by_entity}/{@code by_entities} sequence dimension is also a
 * {@code loop_over} entity, files spanning that dimension must be collapsed into a
 * single item (grouping-key value {@code NA}) so they fuse with the other results,
 * instead of producing one item per value.</p>
 */
class SequentialSetHandlerSpec extends Specification {

    private static BidsFile mk(String path, String suffix, Map<String, String> ents) {
        BidsFile f = new BidsFile(path)
        f.suffix = suffix
        ents.each { k, v -> f.addEntity(k, v) }
        return f
    }

    private static List<BidsChannelData> drain(def queue) {
        List<BidsChannelData> results = []
        queue.each { results << it }
        return results
    }

    def 'sequence entity in loop_over collapses into one fused item'() {
        given: 'a sequential set sequencing over echo, which is also a loop_over entity'
        def handler = new SequentialSetHandler()
        def root = '/bids'
        def config = [
            MEGRE: [
                sequential_set: [
                    by_entity: 'echo'
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        and: 'three echoes for the same subject/session'
        def files = [
            mk('/bids/sub-01/ses-005/anat/sub-01_ses-005_echo-1_MEGRE.nii.gz', 'MEGRE', [sub: '01', ses: '005', echo: '1']),
            mk('/bids/sub-01/ses-005/anat/sub-01_ses-005_echo-2_MEGRE.nii.gz', 'MEGRE', [sub: '01', ses: '005', echo: '2']),
            mk('/bids/sub-01/ses-005/anat/sub-01_ses-005_echo-3_MEGRE.nii.gz', 'MEGRE', [sub: '01', ses: '005', echo: '3'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject', 'session', 'echo'], mapping))

        then: 'exactly one fused item is emitted (echoes are not split)'
        results.size() == 1

        and: 'all echoes are sequenced under the config key'
        def data = results[0].getSuffixData('MEGRE') as Map
        data.nii == [
            'sub-01/ses-005/anat/sub-01_ses-005_echo-1_MEGRE.nii.gz',
            'sub-01/ses-005/anat/sub-01_ses-005_echo-2_MEGRE.nii.gz',
            'sub-01/ses-005/anat/sub-01_ses-005_echo-3_MEGRE.nii.gz'
        ]

        and: 'echo is collapsed to NA so the item fuses with echo:NA results'
        def tuple = results[0].toChannelTuple(['subject', 'session', 'echo'])
        (tuple[0] as List) == ['sub-01', 'ses-005', 'NA']
    }

    def 'sequence entity not in loop_over is unaffected'() {
        given: 'a sequential set sequencing over echo, which is NOT a loop_over entity'
        def handler = new SequentialSetHandler()
        def root = '/bids'
        def config = [
            MEGRE: [
                sequential_set: [
                    by_entity: 'echo'
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        def files = [
            mk('/bids/sub-01/anat/sub-01_echo-1_MEGRE.nii.gz', 'MEGRE', [sub: '01', echo: '1']),
            mk('/bids/sub-01/anat/sub-01_echo-2_MEGRE.nii.gz', 'MEGRE', [sub: '01', echo: '2'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject', 'session'], mapping))

        then: 'a single item with both echoes sequenced'
        results.size() == 1
        def data = results[0].getSuffixData('MEGRE') as Map
        data.nii == [
            'sub-01/anat/sub-01_echo-1_MEGRE.nii.gz',
            'sub-01/anat/sub-01_echo-2_MEGRE.nii.gz'
        ]
    }

    def 'root-level suffix-only JSON sidecars are skipped instead of emitting NA groups'() {
        given: 'a dataset with both real subject echoes and a root-level inherited VFA.json'
        def handler = new SequentialSetHandler()
        def root = '/bids'
        def config = [
            VFA: [
                sequential_set: [
                    by_entity: 'flip'
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        def files = [
            mk('/bids/VFA.json', 'VFA', [:]),
            mk('/bids/sub-01/anat/sub-01_flip-1_VFA.nii.gz', 'VFA', [sub: '01', flip: '1']),
            mk('/bids/sub-01/anat/sub-01_flip-1_VFA.json', 'VFA', [sub: '01', flip: '1']),
            mk('/bids/sub-01/anat/sub-01_flip-2_VFA.nii.gz', 'VFA', [sub: '01', flip: '2']),
            mk('/bids/sub-01/anat/sub-01_flip-2_VFA.json', 'VFA', [sub: '01', flip: '2'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject', 'session', 'run', 'task'], mapping))

        then: 'only the real subject group is emitted'
        results.size() == 1
        results[0].getEntity('sub') == '01'
        (results[0].getSuffixData('VFA') as Map).nii == [
            'sub-01/anat/sub-01_flip-1_VFA.nii.gz',
            'sub-01/anat/sub-01_flip-2_VFA.nii.gz'
        ]
    }

    def 'single-entity sequential sets sort multi-digit values numerically'() {
        given:
        def handler = new SequentialSetHandler()
        def root = '/bids'
        def config = [
            MEGRE: [
                sequential_set: [
                    by_entity: 'echo'
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        def files = [
            mk('/bids/sub-01/anat/sub-01_echo-10_MEGRE.nii.gz', 'MEGRE', [sub: '01', echo: '10']),
            mk('/bids/sub-01/anat/sub-01_echo-2_MEGRE.nii.gz', 'MEGRE', [sub: '01', echo: '2']),
            mk('/bids/sub-01/anat/sub-01_echo-1_MEGRE.nii.gz', 'MEGRE', [sub: '01', echo: '1'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject'], mapping))

        then:
        results.size() == 1
        (results[0].getSuffixData('MEGRE') as Map).nii == [
            'sub-01/anat/sub-01_echo-1_MEGRE.nii.gz',
            'sub-01/anat/sub-01_echo-2_MEGRE.nii.gz',
            'sub-01/anat/sub-01_echo-10_MEGRE.nii.gz'
        ]
    }

    def 'sequential sets sort numeric labels exceeding 32-bit Integer range without overflow'() {
        given: 'session labels larger than Integer.MAX_VALUE (e.g. timestamp/date labels)'
        def handler = new SequentialSetHandler()
        def root = '/bids'
        def config = [
            T1w: [
                sequential_set: [
                    by_entity: 'session'
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        def files = [
            mk('/bids/sub-01/ses-202612311200/anat/sub-01_ses-202612311200_T1w.nii.gz', 'T1w', [sub: '01', ses: '202612311200']),
            mk('/bids/sub-01/ses-202612310900/anat/sub-01_ses-202612310900_T1w.nii.gz', 'T1w', [sub: '01', ses: '202612310900']),
            mk('/bids/sub-01/ses-9999999999/anat/sub-01_ses-9999999999_T1w.nii.gz', 'T1w', [sub: '01', ses: '9999999999'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject'], mapping))

        then: 'labels are sorted numerically via BigInteger without overflow or lexicographic inversion'
        results.size() == 1
        (results[0].getSuffixData('T1w') as Map).nii == [
            'sub-01/ses-9999999999/anat/sub-01_ses-9999999999_T1w.nii.gz',
            'sub-01/ses-202612310900/anat/sub-01_ses-202612310900_T1w.nii.gz',
            'sub-01/ses-202612311200/anat/sub-01_ses-202612311200_T1w.nii.gz'
        ]
    }
}
