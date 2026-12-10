/* groovylint-disable all */
package nfneuro.plugin.util

import nfneuro.plugin.model.BidsFile
import spock.lang.Specification

class BidsCsvParserSpec extends Specification {

    def 'parse should read v4 libBIDS TSV with derivative entities and metadata'() {
        given:
        def parser = new BidsCsvParser()
        File table = File.createTempFile('bids-table', '.tsv')
        table.text = (
            'derivatives\tdatatype\tsubject\ttemplate\tsession\tcohort\tsample\ttask\ttracksys\tacquisition\tnucleus\tvolume\tceagent\ttracer\tstain\treconstruction\tdirection\trun\tmodality\techo\tflip\tinversion\tmtransfer\tpart\tprocessing\themisphere\tspace\tsplit\trecording\tchunk\tatlas\tsegmentation\tscale\tresolution\tdensity\tlabel\tdescription\tfrom\tto\tmode\tsuffix\textension\tpath\n' +
            'fmriprep\tanat\tsub-01\ttpl-MNI152\tses-01\tcohort-control\tNA\ttask-rest\tNA\tacq-highres\tNA\tNA\tNA\tNA\tNA\trec-defaced\tNA\trun-01\tNA\tNA\tNA\tNA\tNA\tNA\tNA\tNA\tspace-MNI152\tNA\tNA\tNA\tatlas-HOA\tseg-gray\tscale-2\tres-1mm\tden-10k\tNA\tdesc-preproc\tfrom-T1w\tto-MNI152\tmode-image\txfm\th5\t/data/derivatives/fmriprep/sub-01/ses-01/anat/sub-01_ses-01_from-T1w_to-MNI152_mode-image_xfm.h5\n'
        )

        when:
        List<BidsFile> files = parser.parse(table)

        then:
        files.size() == 1
        files[0].getEntityValue('sub') == '01'
        files[0].getEntityValue('tpl') == 'MNI152'
        files[0].getEntityValue('ses') == '01'
        files[0].getEntityValue('cohort') == 'control'
        files[0].getEntityValue('acq') == 'highres'
        files[0].getEntityValue('rec') == 'defaced'
        files[0].getEntityValue('space') == 'MNI152'
        files[0].getEntityValue('atlas') == 'HOA'
        files[0].getEntityValue('seg') == 'gray'
        files[0].getEntityValue('scale') == '2'
        files[0].getEntityValue('res') == '1mm'
        files[0].getEntityValue('den') == '10k'
        files[0].getEntityValue('desc') == 'preproc'
        files[0].getEntityValue('from') == 'T1w'
        files[0].getEntityValue('to') == 'MNI152'
        files[0].getEntityValue('mode') == 'image'
        files[0].suffix == 'xfm'
        files[0].getExtensionType() == 'h5'
        files[0].getMetadata('derivatives') == 'fmriprep'
        files[0].getMetadata('datatype') == 'anat'
        files[0].getMetadata('data_type') == null

        cleanup:
        table.delete()
    }

    def 'parse should read custom entity columns and optional json_path'() {
        given:
        def parser = new BidsCsvParser()
        File table = File.createTempFile('bids-table-custom', '.tsv')
        table.text = (
            'derivatives\tdatatype\tsubject\tbodypart\tsuffix\textension\tpath\tjson_path\n' +
            'NA\tanat\tsub-01\tbp-cspine\tT2w\tnii.gz\t/data/sub-01/anat/sub-01_bp-cspine_T2w.nii.gz\t/data/sub-01/anat/sub-01_bp-cspine_T2w.json\n'
        )

        when:
        List<BidsFile> files = parser.parse(table)

        then:
        files.size() == 1
        files[0].getEntityValue('sub') == '01'
        files[0].getEntityValue('bodypart') == 'cspine'
        files[0].sidecarPath == '/data/sub-01/anat/sub-01_bp-cspine_T2w.json'

        cleanup:
        table.delete()
    }

    def 'parse should handle header-only TSV without throwing'() {
        given:
        def parser = new BidsCsvParser()
        File table = File.createTempFile('bids-table-header-only', '.tsv')
        table.text = 'derivatives\tdatatype\tsubject\tsuffix\textension\tpath\n'

        when:
        List<BidsFile> files = parser.parse(table)

        then:
        files.isEmpty()

        cleanup:
        table.delete()
    }

    def 'getEntities should resolve entities from long TSV column names'() {
        given:
        def parser = new BidsCsvParser()
        File table = File.createTempFile('bids-table-entities', '.tsv')
        table.text = (
            'derivatives\tdatatype\tsubject\tsession\tfrom\tsuffix\textension\tpath\n' +
            'NA\tanat\tsub-01\tses-02\tfrom-T1w\tT1w\tnii.gz\t/data/sub-01_ses-02_T1w.nii.gz\n'
        )
        parser.parse(table)

        when:
        Map<String, String> entities = parser.getEntities(['NA', 'anat', 'sub-01', 'ses-02', 'from-T1w', 'T1w', 'nii.gz', '/data/sub-01_ses-02_T1w.nii.gz'])

        then:
        entities == [sub: 'sub-01', ses: 'ses-02', from: 'from-T1w']

        cleanup:
        table.delete()
    }

    def 'parseRow should return null when TSV column count mismatches header'() {
        given:
        def parser = new BidsCsvParser()
        File table = File.createTempFile('bids-table-invalid', '.tsv')
        table.text = (
            'derivatives\tdatatype\tsubject\tsuffix\textension\tpath\n' +
            'NA\tanat\tsub-01\tT1w\tnii.gz\n'
        )

        when:
        List<BidsFile> files = parser.parse(table)

        then:
        files.isEmpty()

        cleanup:
        table.delete()
    }
}
