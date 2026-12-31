package org.jahiduls.sudokuservice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.junit4.SpringRunner;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.address=127.0.0.1"
)
public class SudokuServiceE2ETest {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT)
            .build();

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(uri(path))
                .timeout(REQUEST_TIMEOUT)
                .GET()
                .build();
        return CLIENT.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postJson(String path, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(uri(path))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return CLIENT.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> optionsCors(String path, String origin, String method) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(uri(path))
                .timeout(REQUEST_TIMEOUT)
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method)
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        return CLIENT.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String puzzlePayload(String puzzle) throws Exception {
        return objectMapper.writeValueAsString(java.util.Collections.singletonMap("puzzle", puzzle));
    }

    private String assertSolvedResponse(String clues, HttpResponse<String> resp) throws Exception {
        assertEquals("Unexpected status for /solve: " + resp.body(), 200, resp.statusCode());
        String contentType = resp.headers().firstValue("Content-Type").orElse("");
        assertTrue("Expected JSON content type, got: " + contentType, contentType.contains("application/json"));
        JsonNode json = objectMapper.readTree(resp.body());
        assertNotNull("Expected puzzle field", json.get("puzzle"));
        String solved = json.get("puzzle").asText();
        assertValidSolvedGrid(clues, solved);
        return solved;
    }

    private void assertValidSolvedGrid(String clues, String solved) {
        assertEquals("Solved puzzle must be 81 digits", 81, solved.length());
        assertTrue("Solved puzzle must contain only digits 1-9", solved.matches("^[1-9]{81}$"));
        for (int i = 0; i < 81; i++) {
            char clue = clues.charAt(i);
            if (clue != '0') {
                assertEquals("Clue at index " + i + " must be preserved", clue, solved.charAt(i));
            }
        }
        int fullMask = (1 << 9) - 1;
        for (int r = 0; r < 9; r++) {
            int rowMask = 0;
            int colMask = 0;
            int blockMask = 0;
            int br = (r / 3) * 3;
            int bc = (r % 3) * 3;
            for (int c = 0; c < 9; c++) {
                rowMask |= 1 << (solved.charAt(r * 9 + c) - '1');
                colMask |= 1 << (solved.charAt(c * 9 + r) - '1');
                int cellIdx = (br + c / 3) * 9 + (bc + c % 3);
                blockMask |= 1 << (solved.charAt(cellIdx) - '1');
            }
            assertEquals("Row " + r + " must contain digits 1-9 once", fullMask, rowMask);
            assertEquals("Column " + r + " must contain digits 1-9 once", fullMask, colMask);
            assertEquals("Block " + r + " must contain digits 1-9 once", fullMask, blockMask);
        }
    }

    private void assertErrorResponse(HttpResponse<String> resp, int expectedStatus, String expectedPath) throws Exception {
        assertEquals("Unexpected status: " + resp.body(), expectedStatus, resp.statusCode());
        JsonNode json = objectMapper.readTree(resp.body());
        assertEquals(expectedStatus, json.get("status").asInt());
        assertEquals(expectedPath, json.get("path").asText());
    }

    @Test
    public void helloEndpointReturnsGreeting() throws Exception {
        HttpResponse<String> resp = get("/hello");
        assertEquals(200, resp.statusCode());
        String contentType = resp.headers().firstValue("Content-Type").orElse("");
        assertTrue("Expected text/plain content type, got: " + contentType, contentType.startsWith("text/plain"));
        assertEquals("Hello from SpringBoot!", resp.body());
    }

    @Test
    public void actuatorHealthReportsUp() throws Exception {
        HttpResponse<String> resp = get("/actuator/health");
        assertEquals(200, resp.statusCode());
        JsonNode json = objectMapper.readTree(resp.body());
        assertEquals("UP", json.get("status").asText());
    }

    @Test
    public void rootHalEndpointHandlesOriginAndRejectsPreflight() throws Exception {
        // Spring Data REST serves / as application/hal+json via RepositoryRestHandlerMapping,
        // so WebMvcConfigurer.addCorsMappings("/") does not emit Access-Control-Allow-Origin here.
        HttpResponse<String> getAllowed = CLIENT.send(
                HttpRequest.newBuilder(uri("/")).timeout(REQUEST_TIMEOUT)
                        .header("Origin", "http://localhost:3000").GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, getAllowed.statusCode());
        assertEquals("application/hal+json", getAllowed.headers().firstValue("Content-Type").orElse(""));
        assertTrue(getAllowed.headers().firstValue("Vary").orElse("").contains("Origin"));
        assertFalse(getAllowed.headers().firstValue("Access-Control-Allow-Origin").isPresent());

        HttpResponse<String> preflightAllowed = optionsCors("/", "http://localhost:3000", "GET");
        assertEquals(403, preflightAllowed.statusCode());
        assertFalse(preflightAllowed.headers().firstValue("Access-Control-Allow-Origin").isPresent());

        HttpResponse<String> preflightRejected = optionsCors("/", "http://evil.example", "GET");
        assertEquals(403, preflightRejected.statusCode());
        assertFalse(preflightRejected.headers().firstValue("Access-Control-Allow-Origin").isPresent());
    }

    @Test
    public void solveEndpointSolvesTestDataPuzzlesAndPreservesClues() throws Exception {
        String unsolved = Files.readString(Paths.get("src/test/data/unsolved.txt"), StandardCharsets.UTF_8).trim();
        String hard = Files.readString(Paths.get("src/test/data/hard.txt"), StandardCharsets.UTF_8).trim();
        String puzzleJson = Files.readString(Paths.get("src/test/data/puzzle.json"), StandardCharsets.UTF_8);
        String fromJson = objectMapper.readTree(puzzleJson).get("puzzle").asText();

        assertSolvedResponse(unsolved, postJson("/solve", puzzlePayload(unsolved)));
        assertSolvedResponse(hard, postJson("/solve", puzzlePayload(hard)));
        assertSolvedResponse(fromJson, postJson("/solve", puzzleJson));
    }

    @Test
    public void solveMultiStepIdempotencyAndStatelessnessAcrossFailures() throws Exception {
        String unsolved = Files.readString(Paths.get("src/test/data/unsolved.txt"), StandardCharsets.UTF_8).trim();

        String firstSolution = assertSolvedResponse(unsolved, postJson("/solve", puzzlePayload(unsolved)));
        String idempotentSolution = assertSolvedResponse(firstSolution, postJson("/solve", puzzlePayload(firstSolution)));
        assertEquals(firstSolution, idempotentSolution);

        String unsolvable = "023456789" + "100000000" + "0".repeat(63);
        assertErrorResponse(postJson("/solve", puzzlePayload(unsolvable)), 422, "/solve");
        assertErrorResponse(postJson("/solve", puzzlePayload("123")), 400, "/solve");

        String afterErrors = assertSolvedResponse(unsolved, postJson("/solve", puzzlePayload(unsolved)));
        assertEquals(firstSolution, afterErrors);
    }

    @Test
    public void solveRejectsInvalidFormatWithBadRequest() throws Exception {
        assertErrorResponse(postJson("/solve", puzzlePayload("0".repeat(80))), 400, "/solve");
        assertErrorResponse(postJson("/solve", puzzlePayload("0".repeat(82))), 400, "/solve");
        assertErrorResponse(postJson("/solve", puzzlePayload("a" + "0".repeat(80))), 400, "/solve");
        assertErrorResponse(postJson("/solve", "{\"puzzle\":"), 400, "/solve");
    }

    @Test
    public void solveRejectsInvalidPuzzleConflictsWithBadRequest() throws Exception {
        String rowConflict = "55" + "0".repeat(79);
        String colConflict = "500000000" + "500000000" + "0".repeat(63);
        String blockConflict = "500000000" + "050000000" + "0".repeat(63);

        assertErrorResponse(postJson("/solve", puzzlePayload(rowConflict)), 400, "/solve");
        assertErrorResponse(postJson("/solve", puzzlePayload(colConflict)), 400, "/solve");
        assertErrorResponse(postJson("/solve", puzzlePayload(blockConflict)), 400, "/solve");
    }

    @Test
    public void solveRejectsValidUnsolvablePuzzlesWithUnprocessableEntity() throws Exception {
        String directZeroCandidate = "023456789" + "100000000" + "0".repeat(63);
        // (0,0) is forced to 1, which forces (1,0) to 2, leaving (1,6) with zero candidates.
        String propagationCascadeContradiction = "003456789"
                + "000000000"
                + "000000000"
                + "200000000"
                + "000000000"
                + "000000000"
                + "405678913"
                + "000000000"
                + "000000000";

        assertErrorResponse(postJson("/solve", puzzlePayload(directZeroCandidate)), 422, "/solve");
        assertErrorResponse(postJson("/solve", puzzlePayload(propagationCascadeContradiction)), 422, "/solve");
    }

    @Test
    public void httpProtocolErrorsReturnExpectedStatusCodes() throws Exception {
        assertEquals(405, get("/solve").statusCode());

        HttpRequest plainText = HttpRequest.newBuilder(uri("/solve"))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("plain", StandardCharsets.UTF_8))
                .build();
        assertEquals(415, CLIENT.send(plainText, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).statusCode());

        assertEquals(404, get("/does-not-exist").statusCode());
    }
}
