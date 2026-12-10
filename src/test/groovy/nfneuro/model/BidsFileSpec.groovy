/* groovylint-disable all */
package nfneuro.plugin.model

import spock.lang.Specification

class BidsFileSpec extends Specification {

    def 'supports compound and v4.0 extensions with longest-match precedence'() {
        when:
        def file = new BidsFile(path)

        then:
        file.getExtensionType() == expectedExt
        file.getType() == expectedType
        file.getBasename() == expectedBasename
        file.suffix == expectedSuffix
        file.isPrimaryFile() == expectedPrimary

        where:
        path                                                              | expectedExt  | expectedType | expectedBasename               | expectedSuffix | expectedPrimary
        '/bids/sub-01/anat/sub-01_T1w.nii.gz'                             | 'nii.gz'     | 'nii'        | 'sub-01_T1w'                   | 'T1w'          | true
        '/bids/sub-01/anat/sub-01_dseg.dlabel.nii'                        | 'dlabel.nii' | 'dlabel.nii' | 'sub-01_dseg'                  | 'dseg'         | true
        '/bids/sub-01/anat/sub-01_hemi-L_pial.surf.gii'                   | 'surf.gii'   | 'surf.gii'   | 'sub-01_hemi-L_pial'           | 'pial'         | true
        '/bids/sub-01/func/sub-01_task-rest_bold.func.gii'                | 'func.gii'   | 'func.gii'   | 'sub-01_task-rest_bold'        | 'bold'         | true
        '/bids/sub-01/eeg/sub-01_task-rest_eeg.vhdr'                      | 'vhdr'       | 'vhdr'       | 'sub-01_task-rest_eeg'         | 'eeg'          | false
        '/bids/sub-01/eeg/sub-01_task-rest_eeg.eeg'                       | 'eeg'        | 'eeg'        | 'sub-01_task-rest_eeg'         | 'eeg'          | true
        '/bids/sub-01/func/sub-01_task-rest_physio.tsv.gz'                | 'tsv.gz'     | 'tsv.gz'     | 'sub-01_task-rest_physio'      | 'physio'       | true
        '/bids/sub-01/micr/sub-01_sample-A_BF.ome.zarr'                   | 'ome.zarr'   | 'ome.zarr'   | 'sub-01_sample-A_BF'           | 'BF'           | true
        '/bids/derivatives/fmriprep/sub-01/anat/sub-01_from-T1w_xfm.h5'   | 'h5'         | 'h5'         | 'sub-01_from-T1w_xfm'          | 'xfm'          | true
    }

    def 'prefers authoritative extension metadata from libBIDS.sh over filename fallback'() {
        given:
        def file = new BidsFile('/bids/sub-01/meg/sub-01_task-rest_meg')
        file.addMetadata('extension', 'NA')

        expect:
        file.getExtensionType() == null
        file.getBasename() == 'sub-01_task-rest_meg'
        file.suffix == 'meg'
    }

    def 'does not corrupt suffix when filename contains extension substring'() {
        when:
        def file = new BidsFile('/bids/sub-aniix/anat/sub-aniix_T1w.nii')

        then:
        file.getBasename() == 'sub-aniix_T1w'
        file.suffix == 'T1w'
    }
}
