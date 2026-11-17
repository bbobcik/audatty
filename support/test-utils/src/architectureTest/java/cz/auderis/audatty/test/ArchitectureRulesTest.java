package cz.auderis.audatty.test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.spi.ToolProvider;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.assertj.core.api.Assertions.assertThat;
import static cz.auderis.audatty.test.ArchitectureRules.*;

class ArchitectureRulesTest {
    static Stream<org.junit.jupiter.params.provider.Arguments> rejectsForbiddenDependencies() {
        return Stream.of(
            org.junit.jupiter.params.provider.Arguments.of(Set.of(new GradleEdge(":terminal:core", "implementation", ":app")), Set.of(), ":terminal:core", ":app"),
            org.junit.jupiter.params.provider.Arguments.of(Set.of(new GradleEdge(":app", "implementation", ":support:test-utils")), Set.of(), ":app", ":support:test-utils"),
            org.junit.jupiter.params.provider.Arguments.of(Set.of(new GradleEdge(":app", "implementation", ":mcp:processor")), Set.of(), ":app", ":mcp:processor"),
            org.junit.jupiter.params.provider.Arguments.of(Set.of(new GradleEdge(":ssh", "implementation", ":terminal:swing")), Set.of(), ":ssh", ":terminal:swing"),
            org.junit.jupiter.params.provider.Arguments.of(Set.of(), Set.of(new ClassEdge(":terminal:core", "Core", ":app", "App")), ":terminal:core", ":app"),
            org.junit.jupiter.params.provider.Arguments.of(Set.of(), Set.of(new ClassEdge(":ssh", "Ssh", "desktop", "javax.swing.SwingUtilities")), ":ssh", "javax.swing.SwingUtilities")
        );
    }

    @ParameterizedTest
    @MethodSource
    void rejectsForbiddenDependencies(Set<GradleEdge> declared, Set<ClassEdge> compiled, String consumer, String dependency) throws Exception {
        assertThat(new ArchitectureRules().check(declared, compiled).toString()).contains(consumer, dependency);
    }

    @Test
    void acceptsScopedProjectEdges() throws Exception {
        assertThat(new ArchitectureRules().check(Set.of(
            new GradleEdge(":app", "annotationProcessor", ":mcp:processor"),
            new GradleEdge(":app", "testImplementation", ":support:test-utils"),
            new GradleEdge(":ssh", "integrationTestImplementation", ":terminal:swing")
        ), Set.of())).isEmpty();
    }

    @Test
    void currentCheckoutRespectsProjectAndDesktopRules() throws Exception {
        String prefix = "audatty.architecture.";
        ArchitectureRules rules = new ArchitectureRules();
        Set<String> projects = new HashSet<>();
        for (int i = 0; i < count(prefix + "project.count"); i++) projects.add(required(prefix + "project." + i));
        assertThat(projects).isEqualTo(rules.projects());

        Set<GradleEdge> declared = new HashSet<>();
        for (int i = 0; i < count(prefix + "edge.count"); i++) {
            String key = prefix + "edge." + i + ".";
            declared.add(new GradleEdge(required(key + "consumer"), required(key + "configuration"), required(key + "dependency")));
        }
        Map<String, String> owners = new HashMap<>();
        Set<String> populated = new HashSet<>();
        List<String> args = new ArrayList<>(List.of("-verbose:class", "-filter:none", "--ignore-missing-deps"));
        for (int i = 0; i < count(prefix + "directory.count"); i++) {
            String key = prefix + "directory." + i + ".";
            String project = required(key + "project");
            Path directory = Path.of(required(key + "path"));
            if (!Files.isDirectory(directory)) continue;
            args.add(directory.toString());
            try (Stream<Path> files = Files.walk(directory)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String name = directory.relativize(file).toString().replace('\\', '.').replace('/', '.');
                    name = name.substring(0, name.length() - 6);
                    String previous = owners.putIfAbsent(name, project);
                    if (previous != null && !previous.equals(project)) throw new IllegalStateException("Duplicate class " + name + " in " + previous + " and " + project);
                    populated.add(project);
                }
            }
        }
        assertThat(populated).as("projects with compiled classes").isEqualTo(projects);
        StringWriter output = new StringWriter();
        StringWriter errors = new StringWriter();
        int status = ToolProvider.findFirst("jdeps").orElseThrow(() -> new IllegalStateException("JDK jdeps unavailable"))
            .run(new PrintWriter(output), new PrintWriter(errors), args.toArray(String[]::new));
        assertThat(status).as("jdeps output: %s\n%s", output, errors).isZero();
        Set<ClassEdge> compiled = new HashSet<>();
        for (String line : output.toString().lines().toList()) {
            String[] words = line.trim().split("\\s+");
            if (words.length < 3 || !words[1].equals("->")) continue;
            String consumer = owners.get(words[0]);
            if (consumer == null) continue;
            String dependency = owners.get(words[2]);
            if (dependency != null || words[2].startsWith("java.awt.") || words[2].startsWith("javax.swing.") || words[2].startsWith("javafx.")) {
                compiled.add(new ClassEdge(consumer, words[0], dependency == null ? "desktop" : dependency, words[2]));
            }
        }
        assertThat(compiled).as("parsed cross-project and desktop class references").isNotEmpty();
        assertThat(compiled).as("parsed cross-project class references")
            .anyMatch(edge -> projects.contains(edge.dependency()) && !edge.consumer().equals(edge.dependency()));
        assertThat(rules.check(declared, compiled)).as("declared and compiled architecture violations").isEmpty();
    }

    private static int count(String key) { return Integer.parseInt(required(key)); }
}
