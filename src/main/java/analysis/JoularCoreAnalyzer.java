package analysis;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

public class JoularCoreAnalyzer {

    private static final String CSV_HEADER = "Run Folder,Max Process Power (W),CPU Usage at Max Process (%),Total Power at Max Process (W),Avg Iteration Duration (s),Avg Process Power (W),Avg CPU Usage (%)";

    public static void main(String[] args) throws Exception {
        String rootPath = "Measurement Data/Unit Test Measurements/Component Test Data/Windows HP Laptop/22-04-2026-13-59-47__owners-find-20";
        Path rootDir = Paths.get(rootPath);

        if (!Files.isDirectory(rootDir)) {
            System.err.println("Root directory does not exist: " + rootDir.toAbsolutePath());
            System.exit(1);
        }

        // Collect all joularcore.csv files grouped by their parent run folder
        List<Path> csvFiles = Files.walk(rootDir)
                .filter(p -> p.getFileName().toString().equals("joularcore.csv"))
                .collect(Collectors.toList());

        if (csvFiles.isEmpty()) {
            System.out.println("No joularcore.csv files found under: " + rootDir.toAbsolutePath());
            System.exit(0);
        }

        System.out.println("Found " + csvFiles.size() + " joularcore.csv file(s). Analyzing...");

        List<RunMetrics> allMetrics = new ArrayList<>();

        for (Path csvFile : csvFiles) {
            RunMetrics metrics = analyzeCsv(csvFile);
            if (metrics != null) {
                allMetrics.add(metrics);
            }
        }

        // Write results to Test Data directory
        Path outputDir = Paths.get("Measurement Data/Analysis");
        Files.createDirectories(outputDir);
        Path outputFile = outputDir.resolve("analysis-results.csv");

        try (BufferedWriter writer = Files.newBufferedWriter(outputFile)) {
            writer.write(CSV_HEADER);
            writer.newLine();

            for (RunMetrics m : allMetrics) {
                writer.write(m.toCsvRow());
                writer.newLine();
            }
        }

        System.out.println("Analysis complete. Results written to: " + outputFile.toAbsolutePath());
        System.out.println("Total runs analyzed: " + allMetrics.size());
    }

    /**
     * Analyzes a single joularcore.csv file and extracts run metrics.
     */
    static RunMetrics analyzeCsv(Path csvFile) {
        String runFolderName = csvFile.getParent().getFileName().toString();

        List<Double> processPowers = new ArrayList<>();
        List<Double> cpuUsages = new ArrayList<>();
        List<Double> totalPowers = new ArrayList<>();
        List<Long> timestamps = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(csvFile)) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                System.err.println("Empty CSV file: " + csvFile);
                return null;
            }

            // Parse header to find column indices
            String[] headers = headerLine.split(",");
            int timestampIdx = -1, totalPowerIdx = -1, cpuUsageIdx = -1, processPowerIdx = -1;

            for (int i = 0; i < headers.length; i++) {
                String h = headers[i].trim();
                if (h.equals("Timestamp")) timestampIdx = i;
                else if (h.equals("Total Power (W)")) totalPowerIdx = i;
                else if (h.equals("CPU Usage (%)")) cpuUsageIdx = i;
                else if (h.equals("Process Power (W)")) processPowerIdx = i;
            }

            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;

                String[] parts = line.split(",");
                if (parts.length <= Math.max(timestampIdx, Math.max(totalPowerIdx, Math.max(cpuUsageIdx, processPowerIdx)))) {
                    continue; // skip malformed lines
                }

                try {
                    long ts = Long.parseLong(parts[timestampIdx].trim());
                    double totalPower = Double.parseDouble(parts[totalPowerIdx].trim());
                    double cpuUsage = Double.parseDouble(parts[cpuUsageIdx].trim());
                    double processPower = Double.parseDouble(parts[processPowerIdx].trim());

                    timestamps.add(ts);
                    totalPowers.add(totalPower);
                    cpuUsages.add(cpuUsage);
                    processPowers.add(processPower);
                } catch (NumberFormatException e) {
                    // skip lines with unparseable values
                }
            }
        } catch (IOException e) {
            System.err.println("Error reading file: " + csvFile + " - " + e.getMessage());
            return null;
        }

        if (processPowers.isEmpty()) {
            System.err.println("No valid data rows in: " + csvFile);
            return null;
        }

        // Calculate metrics
        double maxProcessPower = Double.NEGATIVE_INFINITY;
        double cpuAtMaxProcess = 0.0;
        double totalPowerAtMaxProcess = 0.0;

        for (int i = 0; i < processPowers.size(); i++) {
            double pp = processPowers.get(i);
            if (pp > maxProcessPower) {
                maxProcessPower = pp;
                cpuAtMaxProcess = cpuUsages.get(i);
                totalPowerAtMaxProcess = totalPowers.get(i);
            }
        }

        double avgProcessPower = processPowers.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double avgCpuUsage = cpuUsages.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);

        // Calculate average iteration duration from timestamps
        double avgIterationDuration = 0.0;
        if (timestamps.size() > 1) {
            long totalDuration = 0;
            for (int i = 1; i < timestamps.size(); i++) {
                totalDuration += timestamps.get(i) - timestamps.get(i - 1);
            }
            avgIterationDuration = (double) totalDuration / (timestamps.size() - 1);
        }

        return new RunMetrics(
                runFolderName,
                maxProcessPower,
                cpuAtMaxProcess,
                totalPowerAtMaxProcess,
                avgIterationDuration,
                avgProcessPower,
                avgCpuUsage
        );
    }

    /**
     * Holds computed metrics for a single measurement run.
     */
    static class RunMetrics {
        final String runFolderName;
        final double maxProcessPower;
        final double cpuAtMaxProcess;
        final double totalPowerAtMaxProcess;
        final double avgIterationDuration;
        final double avgProcessPower;
        final double avgCpuUsage;

        RunMetrics(String runFolderName, double maxProcessPower, double cpuAtMaxProcess,
                   double totalPowerAtMaxProcess, double avgIterationDuration,
                   double avgProcessPower, double avgCpuUsage) {
            this.runFolderName = runFolderName;
            this.maxProcessPower = maxProcessPower;
            this.cpuAtMaxProcess = cpuAtMaxProcess;
            this.totalPowerAtMaxProcess = totalPowerAtMaxProcess;
            this.avgIterationDuration = avgIterationDuration;
            this.avgProcessPower = avgProcessPower;
            this.avgCpuUsage = avgCpuUsage;
        }

        String toCsvRow() {
            return String.join(",",
                    escapeCsv(runFolderName),
                    String.format(Locale.US, "%.2f", maxProcessPower),
                    String.format(Locale.US, "%.2f", cpuAtMaxProcess),
                    String.format(Locale.US, "%.2f", totalPowerAtMaxProcess),
                    String.format(Locale.US, "%.2f", avgIterationDuration),
                    String.format(Locale.US, "%.2f", avgProcessPower),
                    String.format(Locale.US, "%.2f", avgCpuUsage)
            );
        }

        private String escapeCsv(String value) {
            if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
                return "\"" + value.replace("\"", "\"\"") + "\"";
            }
            return value;
        }
    }
}
