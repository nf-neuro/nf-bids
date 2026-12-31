#!/usr/bin/env nextflow

/*
 * Test workflow for BIDS JSON Inheritance Principle support.
 * Validates inherited sidecar resolution (Path and merged Map)
 * and the use_bids_inheritance opt-out option.
 */

include { fromBIDS } from "plugin/nf-bids"

params.bids_dir             = params.bids_dir ?: "${projectDir}/../data/bids-examples/qmri_vfa"
params.config               = params.config   ?: "${projectDir}/../configs/config_vfa.yaml"
params.libbids_sh           = params.libbids_sh ?: null
params.unpack_json_sidecar  = params.unpack_json_sidecar ?: false
params.use_bids_inheritance = params.use_bids_inheritance != null ? params.use_bids_inheritance : true

workflow test_bids_inheritance {
    main:
        def opts = [
            unpack_json_sidecar : params.unpack_json_sidecar,
            use_bids_inheritance: params.use_bids_inheritance
        ]
        if (params.libbids_sh) {
            opts.libbids_sh = params.libbids_sh
        }
        def ch = channel.fromBIDS(params.bids_dir, params.config, opts)

    emit:
        test_results = ch
}

workflow {
    test_bids_inheritance()
    test_bids_inheritance.out.test_results.view { item ->
        "meta=${item.meta}, keys=${item.keySet()}"
    }
}
