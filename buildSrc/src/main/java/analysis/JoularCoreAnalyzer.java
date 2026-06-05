package analysis;

import org.json.JSONObject;
import org.apache.commons.math3.stat.descriptive.moment.Variance;
import java.io.*;
import java.nio.file.*;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class JoularCoreAnalyzer {

    private static final String CSV_HEADER = "Run Folder,Iterations,Max Process Power (W),CPU Usage at Max Process (%),Total Power at Max Process (W),Avg Iteration Duration (ms),Avg Request Waiting Time (ms),Avg Request Duration (ms),Avg Process Power (W),Avg CPU Usage (%),Avg Total Power (W),Avg Process Power (% of Total)";

    private static final String STATISTICS_CSV_HEADER = "Original Variance (avgProcessPower),Outliers Removed,Cleaned Variance (avgProcessPower),Avg Max Process Power (W),Avg CPU Usage at Max Process (%),Avg Total Power at Max Process (W),Avg Iteration Duration (ms),Avg Request Waiting Time (ms),Avg Request Duration (ms),Avg Process Power (W),Avg CPU Usage (%),Avg Total Power (W),Avg Process Power (% of Total)";

    public static void main(String[] args) throws Exception {
        // Keep a sensible default but allow an override passed as the first argument.
        String rootPath = args.length > 0 ? args[0] : "build/measurements/owners-list-20_n3_i20__02-05-2026-19-36-28";
        Path rootDir = Paths.get(rootPath);

        if (!Files.isDirectory(rootDir)) {
            System.err.println("Root directory does not exist: " + rootDir.toAbsolutePath());
            System.exit(1);
        }

        // Collect all joularcore.csv and k6-summary.json files grouped by their parent run folder
        List<Path> csvFiles = Files.walk(rootDir)
                .filter(p -> p.getFileName().toString().equals("joularcore.csv"))
                .toList();
        List<Path> loadTestingOutputFiles = Files.walk(rootDir)
                .filter(p -> p.getFileName().toString().equals("k6-summary.json"))
                .toList();

        if (csvFiles.isEmpty() && loadTestingOutputFiles.isEmpty()) {
            System.out.println("No joularcore.csv or k6-summary.json files found under: " + rootDir.toAbsolutePath());
            System.exit(0);
        }

        System.out.println("Found " + csvFiles.size() + " joularcore.csv file(s). Analyzing...");

        List<RunMetrics> allMetrics = new ArrayList<>();

        for (int i = 0; i < csvFiles.size(); i++) {
            Path k6SummaryFile = i < loadTestingOutputFiles.size() ? loadTestingOutputFiles.get(i) : null;
            RunMetrics metrics = analyzeFiles(csvFiles.get(i), k6SummaryFile);
            if (metrics != null) {
                allMetrics.add(metrics);
            }
        }

        // Determine the project directory by walking up until we find the build/ folder
        Path current = rootDir.toAbsolutePath();
        Path buildDir = null;
        while (current != null) {
            Path fileName = current.getFileName();
            if (fileName != null && fileName.toString().equals("build")) {
                buildDir = current;
                break;
            }
            current = current.getParent();
        }
        Path projectDir = buildDir != null ? buildDir.getParent() : rootDir.toAbsolutePath();
        Path outputDir = projectDir.resolve("Measurement Data").resolve("Analysis");
        Files.createDirectories(outputDir);
        Path outputFileRunAnalysis = outputDir.resolve("analysis-results-" + rootDir.getName(rootDir.getNameCount() - 1).toString().replace(" ", "_") + ".csv");
        Path outputFileStatisticsAnalysis = outputDir.resolve("statistics-analysis-" + rootDir.getName(rootDir.getNameCount() - 1).toString().replace(" ", "_") + ".csv");
 
        // Write run analysis CSV
        try (BufferedWriter writer = Files.newBufferedWriter(outputFileRunAnalysis)) {
            writer.write(CSV_HEADER);
            writer.newLine();

            for (RunMetrics m : allMetrics) {
                writer.write(m.toCsvRow());
                writer.newLine();
            }
        }

        // Perform statistical analysis on avgProcessPower
        StatisticsResult statsResult = performStatisticalAnalysis(allMetrics);

        // Write statistics analysis CSV
        try (BufferedWriter writer = Files.newBufferedWriter(outputFileStatisticsAnalysis)) {
            writer.write(STATISTICS_CSV_HEADER);
            writer.newLine();
            writer.write(statsResult.toCsvRow());
        }
 
        Path sweepDir = rootDir.getParent();
        if (sweepDir != null) {
            Path sweepAnalysisDir = sweepDir.resolve("analysis");
            Files.createDirectories(sweepAnalysisDir);
            Files.copy(outputFileRunAnalysis, sweepAnalysisDir.resolve(outputFileRunAnalysis.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(outputFileStatisticsAnalysis, sweepAnalysisDir.resolve(outputFileStatisticsAnalysis.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }
 
        System.out.println("Analysis complete. Results written to: " + outputFileRunAnalysis.toAbsolutePath());
        System.out.println("Statistics analysis written to: " + outputFileStatisticsAnalysis.toAbsolutePath());
        if (sweepDir != null) {
            System.out.println("Sweep-local copies written to: " + sweepDir.resolve("analysis").toAbsolutePath());
        }
        System.out.println("Total Measurements analyzed: " + allMetrics.size());
    }
/**
     * Analyzes a single joularcore.csv file and extracts run metrics.
     */
    static RunMetrics analyzeFiles(Path csvFile, Path k6SummaryFile) {
        String runFolderName = csvFile.getParent().getFileName().toString();
        int iterations = extractIterationsFromFolderName(runFolderName);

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
                int maxIdx = Math.max(timestampIdx, Math.max(totalPowerIdx, Math.max(cpuUsageIdx, processPowerIdx)));
                if (parts.length <= maxIdx) {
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
                    // Skip rows with invalid numeric data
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

        // Data from k6 summary
        double avgIterationDuration = 0.0;
        double avgReqWaitingTime = 0.0;
        double avgReqDuration = 0.0;
        if (k6SummaryFile != null && Files.exists(k6SummaryFile)) {
            try {
                JSONObject k6Summary = new JSONObject(Files.readString(k6SummaryFile));
                JSONObject metrics = k6Summary.optJSONObject("metrics");
                if (metrics != null) {
                    avgIterationDuration = metrics.optJSONObject("iteration_duration") != null
                            ? metrics.getJSONObject("iteration_duration").optDouble("avg", 0.0)
                            : avgIterationDuration;
                    avgReqWaitingTime = metrics.optJSONObject("http_req_waiting") != null
                            ? metrics.getJSONObject("http_req_waiting").optDouble("avg", 0.0)
                            : avgReqWaitingTime;
                    avgReqDuration = metrics.optJSONObject("http_req_duration") != null
                            ? metrics.getJSONObject("http_req_duration").optDouble("avg", 0.0)
                            : avgReqDuration;
                    JSONObject iterationMetrics = metrics.optJSONObject("iterations");
                    if (iterationMetrics != null && iterationMetrics.has("count")) {
                        iterations = iterationMetrics.optInt("count", iterations);
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException("Failed to read k6 summary file: " + k6SummaryFile, e);
            }

        }

        int sampleCount = processPowers.size();
        if (sampleCount == 0) {
            return null;
        }

        double avgProcessPower = sumProcessPower / sampleCount;
        double avgTotalPower = sumTotalPower / sampleCount;
        double avgCpuUsage = sumCpuUsage / sampleCount;
        int measurementCount = iterations > 0 ? iterations : sampleCount;
        double avgProcessPowerPercentOfTotal = avgTotalPower != 0.0 ? (avgProcessPower / avgTotalPower) * 100 : 0.0;

        return new RunMetrics(
                runFolderName,
                measurementCount,
                maxProcessPower,
                cpuAtMaxProcess,
                totalPowerAtMaxProcess,
                avgIterationDuration,
                avgReqWaitingTime,
                avgReqDuration,
                avgProcessPower,
                avgCpuUsage,
                avgTotalPower,
                avgProcessPowerPercentOfTotal
        );
    }

    /**
     * Computed metrics for a single measurement run.
     */
    record RunMetrics(String runFolderName, int measurements, double maxProcessPower, double cpuAtMaxProcess,
                      double totalPowerAtMaxProcess, double avgIterationDuration, double avgReqWaitingTime, double avgReqDuration,
                      double avgProcessPower, double avgCpuUsage, double avgTotalPower, double avgProcessPowerPercentOfTotal) {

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


    /**
     * Result of statistical analysis after outlier removal.
     */
    record StatisticsResult(double originalVariance, int outliersRemoved, double cleanedVariance,
                            double avgMaxProcessPower, double avgCpuAtMaxProcess, double avgTotalPowerAtMaxProcess,
                            double avgIterationDuration, double avgReqWaitingTime, double avgReqDuration,
                            double avgProcessPower, double avgCpuUsage, double avgTotalPower,
                            double avgProcessPowerPercentOfTotal) {

        String toCsvRow() {
            return String.join(",",
                    String.valueOf(originalVariance),
                    String.valueOf(outliersRemoved),
                    String.valueOf(cleanedVariance),
                    String.valueOf(avgMaxProcessPower),
                    String.valueOf(avgCpuAtMaxProcess),
                    String.valueOf(avgTotalPowerAtMaxProcess),
                    String.valueOf(avgIterationDuration),
                    String.valueOf(avgReqWaitingTime),
                    String.valueOf(avgReqDuration),
                    String.valueOf(avgProcessPower),
                    String.valueOf(avgCpuUsage),
                    String.valueOf(avgTotalPower),
                    String.valueOf(avgProcessPowerPercentOfTotal)
            );
        }
    }

    /**
     * Performs statistical analysis on the collection of RunMetrics.
     * Calculates variance of avgProcessPower, identifies outliers using IQR method,
     * removes them, and calculates new metrics on the cleaned data.
     *
     */
    static StatisticsResult performStatisticalAnalysis(List<RunMetrics> allMetrics) {
        if (allMetrics.isEmpty()) {
            throw new RuntimeException("No metrics to analyze.");
        }

        // Calculate original variance of avgProcessPower
        Variance variance = new Variance();
        double originalVariance = variance.evaluate(allMetrics.stream()
                .mapToDouble(m -> m.avgProcessPower)
                .toArray());

        // Identify outliers using IQR method
        List<RunMetrics> cleanedMetrics = removeOutliers(allMetrics);
        int outliersRemoved = allMetrics.size() - cleanedMetrics.size();

        // Calculate cleaned variance
        double cleanedVariance = 0;
        if (!cleanedMetrics.isEmpty()) {
            cleanedVariance = variance.evaluate(cleanedMetrics.stream()
                    .mapToDouble(m -> m.avgProcessPower)
                    .toArray());
        }

        // Calculate averages of all metrics after outlier removal
        List<RunMetrics> metricsToAverage = cleanedMetrics.isEmpty() ? allMetrics : cleanedMetrics;

        double sumMaxProcessPower = 0;
        double sumCpuAtMaxProcess = 0;
        double sumTotalPowerAtMaxProcess = 0;
        double sumIterationDuration = 0;
        double sumReqWaitingTime = 0;
        double sumReqDuration = 0;
        double sumProcessPower = 0;
        double sumCpuUsage = 0;
        double sumTotalPower = 0;
        double sumProcessPowerPercentOfTotal = 0;

        for (RunMetrics m : metricsToAverage) {
            sumMaxProcessPower += m.maxProcessPower;
            sumCpuAtMaxProcess += m.cpuAtMaxProcess;
            sumTotalPowerAtMaxProcess += m.totalPowerAtMaxProcess;
            sumIterationDuration += m.avgIterationDuration;
            sumReqWaitingTime += m.avgReqWaitingTime;
            sumReqDuration += m.avgReqDuration;
            sumProcessPower += m.avgProcessPower;
            sumCpuUsage += m.avgCpuUsage;
            sumTotalPower += m.avgTotalPower;
            sumProcessPowerPercentOfTotal += m.avgProcessPowerPercentOfTotal();
        }

        int count = metricsToAverage.size();
        return new StatisticsResult(
                originalVariance,
                outliersRemoved,
                cleanedVariance,
                sumMaxProcessPower / count,
                sumCpuAtMaxProcess / count,
                sumTotalPowerAtMaxProcess / count,
                sumIterationDuration / count,
                sumReqWaitingTime / count,
                sumReqDuration / count,
                sumProcessPower / count,
                sumCpuUsage / count,
                sumTotalPower / count,
                sumProcessPowerPercentOfTotal / count
        );
    }

    /**
     * Removes outliers from the list of RunMetrics using the IQR method on avgProcessPower.
     */
    static List<RunMetrics> removeOutliers(List<RunMetrics> metrics) {
        if (metrics.size() < 4) {
            // Need at least 4 points for IQR calculation
            return new ArrayList<>(metrics);
        }

        double[] values = metrics.stream()
                .mapToDouble(m -> m.avgProcessPower)
                .sorted()
                .toArray();

        double q1 = getPercentile(values, 25);
        double q3 = getPercentile(values, 75);
        double iqr = q3 - q1;

        double lowerBound = q1 - 1.5 * iqr;
        double upperBound = q3 + 1.5 * iqr;

        List<RunMetrics> cleaned = new ArrayList<>();
        for (RunMetrics m : metrics) {
            if (m.avgProcessPower >= lowerBound && m.avgProcessPower <= upperBound) {
                cleaned.add(m);
            }
        }

        return cleaned.isEmpty() ? new ArrayList<>(metrics) : cleaned;
    }

    /**
     * Calculates the percentile value from a sorted array.
     */
    static double getPercentile(double[] sortedValues, double percentile) {
        if (sortedValues.length < 4) {
            throw new RuntimeException("Array must have at least 4 elements to calculate percentile.");
        }

        double index = (percentile / 100.0) * (sortedValues.length - 1);
        int lower = (int) Math.floor(index);
        int upper = (int) Math.ceil(index);

        if (lower == upper) {
            return sortedValues[lower];
        }

        double fraction = index - lower;
        return sortedValues[lower] + fraction * (sortedValues[upper] - sortedValues[lower]);
    }

    private static int extractIterationsFromFolderName(String folderName) {
        if (folderName == null) {
            return 0;
        }
        Matcher matcher = Pattern.compile("_i(\\d+)").matcher(folderName);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }
}
