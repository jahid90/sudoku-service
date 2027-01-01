package org.jahiduls.sudokuservice;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GradleBuildConfigTest {

    private static final Pattern GRADLE_9_DIST = Pattern.compile(
            "(?m)^distributionUrl=https\\\\?://services\\.gradle\\.org/distributions/gradle-9\\.\\d+(\\.\\d+)?-(bin|all)\\.zip$"
    );
    private static final Pattern JAVA_VERSION = Pattern.compile("java-version:\\s*['\"]?(\\d+)");

    @Test
    public void gradleWrapperTargetsGradle9() throws IOException {
        String properties = Files.readString(
                Paths.get("gradle/wrapper/gradle-wrapper.properties"),
                StandardCharsets.UTF_8
        );
        assertTrue(
                "Expected gradle-wrapper.properties to reference a Gradle 9 distribution, got:\n" + properties,
                GRADLE_9_DIST.matcher(properties).find()
        );
    }

    @Test
    public void jacocoReportUsesRequiredPropertyInsteadOfRemovedEnabledApi() throws IOException {
        String buildGradle = Files.readString(Paths.get("build.gradle"), StandardCharsets.UTF_8);
        assertTrue("Expected xml.required = true in build.gradle", buildGradle.contains("xml.required = true"));
        assertTrue("Expected html.required = true in build.gradle", buildGradle.contains("html.required = true"));
        assertFalse("Removed Gradle API xml.enabled must not appear in build.gradle", buildGradle.contains("xml.enabled"));
        assertFalse("Removed Gradle API html.enabled must not appear in build.gradle", buildGradle.contains("html.enabled"));
    }

    @Test
    public void workflowJavaVersionsSupportGradle9() throws IOException {
        Path workflowsDir = Paths.get(".github/workflows");
        List<Path> workflowFiles;
        try (Stream<Path> paths = Files.list(workflowsDir)) {
            workflowFiles = paths
                    .filter(p -> p.toString().endsWith(".yml") || p.toString().endsWith(".yaml"))
                    .collect(Collectors.toList());
        }
        assertFalse("Expected workflow files under .github/workflows", workflowFiles.isEmpty());

        boolean sawJavaVersion = false;
        for (Path workflow : workflowFiles) {
            String content = Files.readString(workflow, StandardCharsets.UTF_8);
            Matcher matcher = JAVA_VERSION.matcher(content);
            while (matcher.find()) {
                sawJavaVersion = true;
                int majorVersion = Integer.parseInt(matcher.group(1));
                assertTrue(
                        workflow + " configures java-version " + majorVersion + ", but Gradle 9 requires Java 17+",
                        majorVersion >= 17
                );
            }
        }
        assertTrue("Expected at least one java-version declaration in workflows", sawJavaVersion);
    }
}
