package de.upb.ra;

import picocli.CommandLine;

public class Main {
    public static void main(String[] args) {
        int exitCode = new CommandLine(new CliArgParser()).execute(args);
        System.exit(exitCode);
    }
}

// java -jar target/SoftwareMetricsComputer-1.0.0.jar -c /Users/jupitron/jupitron/work/phd/wsrmf/evaluate_critic_assess_model/projects/codemetrics4j/runnable/codemetrics4j/bin/codemetrics4j -o testing -p /Users/jupitron/jupitron/work/phd/wsrmf/evaluate_critic_assess_model/projects/WebGoat