package analysis;

import org.json.JSONObject;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class JoularCoreAnalyzer {

    private static final String CSV_HEADER = "Run Folder,Iterations,Max Process Power (W),CPU Usage at Max Process (%),Total Power at Max Process (W),Avg Iteration Duration (s), Avg Request Waiting Time (ms), Avg Request Duration, Avg Process Power (W),Avg CPU Usage (%),Avg Total Power (W), Avg Process Power (% of Total)";

    public static void main(String[] args) throws Exception {
        // Keep a sensible default but allow an override passed as the first argument.
        String rootPath = args.length > 0 ? args[0] : "build/measurements/owners-list-20_n3_i20__02-05-2026-19-36-28";
        Path rootDir = Paths.get(rootPath);

        if (!Files.isDirectory(rootDir)) {
            System.err.println("Root directory does not exist: " + rootDir.toAbsolutePath());
            System.exit(1);
        }

        // Collect all joularcore.csv and k6-summary.json files and group them by their parent run folder
        Map<Path, Path> csvByParent = new HashMap<>();
        Map<Path, Path> k6ByParent = new HashMap<>();

        Files.walk(rootDir).forEach(p -> {
            String name = p.getFileName().toString();
            if (name.equals("joularcore.csv")) {
                csvByParent.put(p.getParent(), p);
            } else if (name.equals("k6-summary.json")) {
                k6ByParent.put(p.getParent(), p);
            }
        });

        if (csvByParent.isEmpty() && k6ByParent.isEmpty()) {
            System.out.println("No joularcore.csv or k6-summary.json files found under: " + rootDir.toAbsolutePath());
            System.exit(0);
        }

        System.out.println("Found " + csvByParent.size() + " joularcore.csv file(s). Analyzing...");

        List<RunMetrics> allMetrics = new ArrayList<>();

        for (Map.Entry<Path, Path> entry : csvByParent.entrySet()) {
            Path parent = entry.getKey();
            Path csv = entry.getValue();
            Path k6 = k6ByParent.get(parent); // may be null
            RunMetrics metrics = analyzeFiles(csv, k6);
            if (metrics != null) {
                allMetrics.add(metrics);
            }
        }

        // Write results to Test Data directory
        Path outputDir = Paths.get("Measurement Data/Analysis");
        Files.createDirectories(outputDir);
        Path outputFile = outputDir.resolve("analysis-results-" + rootDir.getName(rootDir.getNameCount() - 1).toString().replace(" ", "_") + ".csv");

        try (BufferedWriter writer = Files.newBufferedWriter(outputFile)) {
            writer.write(CSV_HEADER);
            writer.newLine();

            for (RunMetrics m : allMetrics) {
                writer.write(m.toCsvRow());
                writer.newLine();
            }
        }

        System.out.println("Analysis complete. Results written to: " + outputFile.toAbsolutePath());
        System.out.println("Total Measurements analyzed: " + allMetrics.size());
    }

    /**
     * Analyzes a single joularcore.csv file and extracts run metrics.
     */
    static RunMetrics analyzeFiles(Path csvFile, Path k6SummaryFile) {
        String runFolderName = csvFile.getParent().getFileName().toString();

        List<Double> processPowers = new ArrayList<>();
        List<Double> cpuUsages = new ArrayList<>();
        List<Double> totalPowers = new ArrayList<>();
        List<Long> timestamps = new ArrayList<>();

        int iterations = 0;
        String parent = csvFile.getParent().toString();
        // Prefer the new naming token: _i<digits>
        Pattern pNew = Pattern.compile(".*_i(\\d+).*__.*");
        Matcher mNew = pNew.matcher(parent);
        if (mNew.find()) {
            iterations = Integer.parseInt(mNew.group(1));
        } else {
            // Fallback to legacy pattern: -<digits>__
            Pattern pLegacy = Pattern.compile(".*-(\\d+)__.*");
            Matcher mLegacy = pLegacy.matcher(parent);
            if (mLegacy.find()) {
                iterations = Integer.parseInt(mLegacy.group(1));
            } else {
                iterations = 0; // duration-based or unknown
            }
        }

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
                switch (h) {
                    case "Timestamp" -> timestampIdx = i;
                    case "Total Power (W)" -> totalPowerIdx = i;
                    case "CPU Usage (%)" -> cpuUsageIdx = i;
                    case "Process Power (W)" -> processPowerIdx = i;
                }
            }

            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;

                String[] parts = line.split(",");
                if (parts.length <= Math.max(timestampIdx, Math.max(totalPowerIdx, Math.max(cpuUsageIdx, processPowerIdx)))) {
                    continue;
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
                    // do nothing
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

        double sumTotalPower = 0.0;
        double sumProcessPower = 0.0;
        double sumCpuUsage = 0.0;
        for (int i = 0; i < processPowers.size(); i++) {
            double pp = processPowers.get(i);
            if (pp > maxProcessPower) {
                maxProcessPower = pp;
                cpuAtMaxProcess = cpuUsages.get(i);
                totalPowerAtMaxProcess = totalPowers.get(i);
            }
            sumTotalPower += totalPowers.get(i);
            sumProcessPower += processPowers.get(i);
            sumCpuUsage += cpuUsages.get(i);
        }

        double avgProcessPower = sumProcessPower / iterations;
        double avgTotalPower = sumTotalPower / iterations;
        double avgCpuUsage = sumCpuUsage / iterations;

        // Data from k6 summary
        double avgIterationDuration = 0.0;
        double avgReqWaitingTime = 0.0;
        double avgReqDuration = 0.0;
        if (k6SummaryFile != null && Files.exists(k6SummaryFile)) {
            try {
                JSONObject k6Summary = new JSONObject(Files.readString(k6SummaryFile));
                JSONObject metrics = k6Summary.getJSONObject("metrics");
                avgIterationDuration = metrics.getJSONObject("iteration_duration").getDouble("avg");
                avgReqWaitingTime = metrics.getJSONObject("http_req_waiting").getDouble("avg");
                avgReqDuration = metrics.getJSONObject("http_req_duration").getDouble("avg");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }

        }

        return new RunMetrics(
                runFolderName,
                iterations,
                maxProcessPower,
                cpuAtMaxProcess,
                totalPowerAtMaxProcess,
                avgIterationDuration,
                avgReqWaitingTime,
                avgReqDuration,
                avgProcessPower,
                avgCpuUsage,
                avgTotalPower
        );
    }

    /**
     * Computed metrics for a single measurement run.
     */
    static class RunMetrics {
        final String runFolderName;
        final int measurements;
        final double maxProcessPower;
        final double cpuAtMaxProcess;
        final double totalPowerAtMaxProcess;
        final double avgIterationDuration;
        final double avgReqWaitingTime;
        final double avgReqDuration;
        final double avgProcessPower;
        final double avgCpuUsage;
        final double avgTotalPower;
        final double avgProcessPowerPercentOfTotal;

        RunMetrics(String runFolderName, int measurements, double maxProcessPower, double cpuAtMaxProcess,
                   double totalPowerAtMaxProcess, double avgIterationDuration, double avgReqWaitingTime, double avgReqDuration,
                   double avgProcessPower, double avgCpuUsage, double avgTotalPower) {
            this.runFolderName = runFolderName;
            this.measurements = measurements;
            this.maxProcessPower = maxProcessPower;
            this.cpuAtMaxProcess = cpuAtMaxProcess;
            this.totalPowerAtMaxProcess = totalPowerAtMaxProcess;
            this.avgIterationDuration = avgIterationDuration;
            this.avgReqWaitingTime = avgReqWaitingTime;
            this.avgReqDuration = avgReqDuration;
            this.avgProcessPower = avgProcessPower;
            this.avgCpuUsage = avgCpuUsage;
            this.avgTotalPower = avgTotalPower;
            this.avgProcessPowerPercentOfTotal = avgProcessPower / avgTotalPower * 100;
        }

        String toCsvRow() {
            return String.join(",",
                    escapeCsv(runFolderName),
                    String.valueOf(measurements),
                    String.valueOf(maxProcessPower),
                    String.valueOf(cpuAtMaxProcess),
                    String.valueOf(totalPowerAtMaxProcess),
                    String.valueOf(avgIterationDuration),
                    String.valueOf(avgReqWaitingTime),
                    String.valueOf(avgReqDuration),
                    String.valueOf(avgProcessPower),
                    String.valueOf(avgCpuUsage),
                    String.valueOf(avgTotalPower),
                    String.valueOf(avgProcessPowerPercentOfTotal)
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
