package nfneuro.plugin.parser

import groovy.transform.CompileStatic
import groovy.util.logging.Slf4j
import nextflow.Session
import groovyx.gpars.dataflow.DataflowQueue
import nfneuro.plugin.model.BidsEntity
import nfneuro.plugin.model.BidsFile
import nfneuro.plugin.model.BidsDataset
import nfneuro.plugin.util.BidsCsvParser
import nfneuro.plugin.util.BidsLogger

/**
 * Main BIDS dataset parser.
 *
 * <p>Orchestrates dataset parsing by delegating to {@link LibBidsShWrapper} to execute
 * the {@code libBIDSsh_parse_bids_to_table} bash function, then converting the resulting
 * TSV into {@link nfneuro.plugin.model.BidsFile} objects via {@link nfneuro.plugin.util.BidsCsvParser},
 * and finally assembling them into a {@link nfneuro.plugin.model.BidsDataset}.</p>
 */
@Slf4j
@CompileStatic
class BidsParser {

    private final Session session
    private final LibBidsShWrapper libBidsWrapper
    private final BidsCsvParser csvParser

    /**
     * Construct a parser bound to the given Nextflow session.
     *
     * @param session the active Nextflow session (reserved for future session-scoped configuration)
     */
    BidsParser(Session session) {
        this.session = session
        this.libBidsWrapper = new LibBidsShWrapper()
        this.csvParser = new BidsCsvParser()
    }

    /**
     * Parse BIDS dataset to BidsDataset object
     *
     * Uses libBIDS.sh to scan BIDS directory and create structured dataset
     *
     * @param bidsDir Path to BIDS dataset directory
     * @param libBidsShPath Path to libBIDS.sh script (optional)
     * @return BidsDataset object
     *
     * @reference libbids_sh_parse process:
     *            https://github.com/agahkarakuzu/bids2nf/blob/main/modules/parsers/lib_bids_sh_parser.nf#L1-L28
     */
    BidsDataset parseToDataset(
        String bidsDir,
        String libBidsShPath = null,
        Boolean bidsignore = true,
        Boolean defaultIgnores = true,
        Boolean bidsInheritance = true,
        Boolean resolveSidecarChains = false
    ) {
        BidsLogger.logProgress("nf-bids-parser", "Parsing BIDS dataset: ${bidsDir}")

        // Execute libBIDS.sh wrapper and clean up the temporary TSV once parsed
        def tableFile = libBidsWrapper.parseBidsToTable(
            bidsDir, libBidsShPath, bidsignore, defaultIgnores, bidsInheritance
        )
        List<BidsFile> bidsFiles
        try {
            bidsFiles = csvParser.parse(tableFile)
        } finally {
            tableFile?.delete()
        }

        // Resolve full root-to-leaf inheritance chains when needed (e.g. unpack_json_sidecar)
        if (bidsInheritance && resolveSidecarChains) {
            List<String> primaryPaths = bidsFiles
                .findAll { BidsFile f -> f.isPrimaryFile() }
                .collect { BidsFile f -> f.path }
            if (!primaryPaths.isEmpty()) {
                Map<String, List<String>> chains = libBidsWrapper.resolveInheritedSidecars(
                    bidsDir, primaryPaths, libBidsShPath
                )
                bidsFiles.each { BidsFile f ->
                    List<String> chain = chains[f.path]
                    if (chain) {
                        f.inheritedSidecars = chain
                        if (!f.sidecarPath) {
                            f.addAssociatedFile(chain[-1])
                        }
                    }
                }
            }
        }

        // Create BidsDataset
        def dataset = new BidsDataset(bidsDir)
        bidsFiles.each { file ->
            dataset.addFile(file)
        }

        // Load additional dataset metadata
        dataset.loadParticipants()

        BidsLogger.logSuccess("nf-bids-parser",
            "Parsed ${bidsFiles.size()} files from dataset '${dataset.name}'")

        return dataset
    }

}
