/* groovylint-disable all */
package nfneuro.grouping

import nfneuro.plugin.grouping.NamedSetHandler
import nfneuro.plugin.model.BidsChannelData
import nfneuro.plugin.model.BidsFile
import nfneuro.plugin.util.SuffixMapper
import spock.lang.Specification

class NamedSetHandlerSpec extends Specification {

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

    def 'named set skips sidecar-only groups and handles sidecarPath safely'() {
        given:
        def handler = new NamedSetHandler()
        def root = '/bids'
        def config = [
            MTS: [
                named_set: [
                    MTw: [flip: 'flip-1', mtransfer: 'mt-on']
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        def primary = mk('/bids/sub-01/anat/sub-01_flip-1_mt-on_MTS.nii.gz', 'MTS', [sub: '01', flip: '1', mt: 'on'])
        primary.addAssociatedFile('/bids/sub-01/anat/sub-01_flip-1_mt-on_MTS.json')
        def files = [
            mk('/bids/flip-1_mt-on_MTS.json', 'MTS', [flip: '1', mt: 'on']),
            primary,
            mk('/bids/sub-01/anat/sub-01_flip-1_mt-on_MTS.json', 'MTS', [sub: '01', flip: '1', mt: 'on'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject'], mapping))

        then:
        results.size() == 1
        results[0].getEntity('sub') == '01'
        def mtw = (results[0].getSuffixData('MTS') as Map).MTw as Map
        mtw.nii == 'sub-01/anat/sub-01_flip-1_mt-on_MTS.nii.gz'
        mtw.json == 'sub-01/anat/sub-01_flip-1_mt-on_MTS.json'
    }

    def 'named set applies parts grouping with datasetRoot argument'() {
        given:
        def handler = new NamedSetHandler()
        def root = '/bids'
        def config = [
            TB1TFL: [
                named_set: [
                    parts: ['mag', 'phase'],
                    anat: [acquisition: 'acq-anat']
                ]
            ]
        ]
        def mapping = SuffixMapper.suffixMapping(config)

        def files = [
            mk('/bids/sub-01/fmap/sub-01_acq-anat_TB1TFL.nii.gz', 'TB1TFL', [sub: '01', acq: 'anat'])
        ]

        when:
        def results = drain(handler.process(root, files, config, ['subject'], mapping))

        then:
        noExceptionThrown()
        results.size() == 1
    }
}
