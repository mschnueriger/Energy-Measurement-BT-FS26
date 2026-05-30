package analysis;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

public class JoularCoreAnalyzerTest {

    @Test
    public void analyzeFiles_parsesIterationsAndReadsFiles() throws IOException {
        Path tmp = Files.createTempDirectory("joular-analyzer-test");
        Path runDir = tmp.resolve("sample_n1_i2__2026-05-03");
        Files.createDirectories(runDir);

        Path csv = runDir.resolve("joularcore.csv");
        String header = "Timestamp,Total Power (W),CPU Usage (%),Process Power (W)\n";
        String row = "1000,50.0,20.0,10.0\n";
        Files.writeString(csv, header + row);

        Path k6 = runDir.resolve("k6-summary.json");
        String k6Json = "{\"metrics\":{\"iteration_duration\":{\"avg\":1.23},\"http_req_waiting\":{\"avg\":4.5},\"http_req_duration\":{\"avg\":6.7}}}";
        Files.writeString(k6, k6Json);

        JoularCoreAnalyzer.RunMetrics metrics = JoularCoreAnalyzer.analyzeFiles(csv, k6);
        assertNotNull(metrics, "Metrics should not be null");
        // Iterations should be parsed from folder name token _i2
        assertEquals(2, metrics.measurements());
        String rowCsv = metrics.toCsvRow();
        assertTrue(rowCsv.contains("sample_n1_i2__2026-05-03"));
    }
}
