package de.upb.ra;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.io.File;
import java.util.concurrent.Callable;

/**
 * Command Line Arguments parser for Picocli.
 * The main logic of the app starts from the run method.
 *
 * @author Ranjith K
 */
@Slf4j
@Command(name = "cm4j", mixinStandardHelpOptions = true, version = "cm4j 1.0.0",
        description = "Code Metrics For Java")
public class CliArgParser implements Callable<Integer> {

    @Option(
            names = {"-p", "--project-path"},
            description = "Project's root directory's path.",
            required = true
    )
    private File projPath;

    @Option(
            names = {"-o", "--output-path"},
            description = "Output root directory path.",
            required = true
    )
    private File outPath;

    @Option(
            names = {"-c", "--codemetric4j-path"},
            description = "Path to the codemetric4j executable.",
            required = true
    )
    private File cm4jPath;

    /**
     * First parses the command line arguments and then kicks off the main logic of the app.
     *
     * @return Return Code, 0 mean success.
     * @throws Exception Exception if fails to parse the command line arguments.
     */
    @Override
    public Integer call() throws Exception {
        SoftwareMetricsExtractor.run(projPath, outPath);
        CodeMetric4jExtractor.run(projPath, outPath, cm4jPath);
        return 0;
    }
}
