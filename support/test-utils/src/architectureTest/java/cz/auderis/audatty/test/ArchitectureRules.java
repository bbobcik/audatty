package cz.auderis.audatty.test;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

final class ArchitectureRules {
    record GradleEdge(String consumer, String configuration, String dependency) {}
    record ClassEdge(String consumer, String consumerClass, String dependency, String dependencyClass) {}
    record Violation(String consumer, String dependency, String scope, String rule) {}

    private final Set<String> projects;
    private final Set<String> allow;
    private final Set<String> exceptions;
    private final Set<String> desktopRestricted;
    private final Set<String> internalDeny;

    ArchitectureRules() throws IOException {
        Properties policy = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of(required("audatty.architecture.policy")))) {
            policy.load(reader);
        }
        projects = values(policy, "projects");
        allow = values(policy, "allow");
        exceptions = values(policy, "exceptions");
        desktopRestricted = values(policy, "desktopRestricted");
        internalDeny = values(policy, "internalDeny");
    }

    Set<String> projects() { return projects; }

    List<Violation> check(Set<GradleEdge> declared, Set<ClassEdge> compiled) {
        List<Violation> violations = new ArrayList<>();
        for (GradleEdge edge : declared) {
            String pair = edge.consumer() + "|" + edge.dependency();
            String triple = edge.consumer() + "|" + edge.configuration() + "|" + edge.dependency();
            if (!allow.contains(pair) && !exceptions.contains(triple)) {
                violations.add(new Violation(edge.consumer(), edge.dependency(), edge.configuration(), "project allowlist"));
            }
        }
        for (ClassEdge edge : compiled) {
            String name = edge.dependencyClass();
            boolean desktop = name.startsWith("java.awt.") || name.startsWith("javax.swing.") || name.startsWith("javafx.");
            if (desktopRestricted.contains(edge.consumer()) && desktop) {
                violations.add(new Violation(edge.consumer() + "/" + edge.consumerClass(), name, "compiled main", "desktop restriction"));
            } else if (projects.contains(edge.dependency()) && !edge.consumer().equals(edge.dependency())
                    && !allow.contains(edge.consumer() + "|" + edge.dependency())) {
                violations.add(new Violation(edge.consumer() + "/" + edge.consumerClass(), edge.dependency() + "/" + name, "compiled main", "project allowlist"));
            }
            if (edge.consumer().equals(edge.dependency())) {
                for (String rule : internalDeny) {
                    String[] direction = rule.split("\\|", -1);
                    if (matches(direction[0], edge.consumerClass()) && matches(direction[1], name)) {
                        violations.add(new Violation(edge.consumer() + "/" + edge.consumerClass(), edge.dependency() + "/" + name, "compiled main", "internal direction"));
                    }
                }
            }
        }
        return violations;
    }

    private static boolean matches(String selector, String binaryName) {
        String outer = binaryName.split("\\$", 2)[0];
        if (selector.startsWith("class:")) return outer.equals(selector.substring(6));
        if (selector.startsWith("package:")) {
            int separator = outer.lastIndexOf('.');
            return separator >= 0 && outer.substring(0, separator).equals(selector.substring(8));
        }
        throw new IllegalStateException("Unknown internal direction selector: " + selector);
    }

    private static Set<String> values(Properties policy, String key) {
        String value = policy.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing policy: " + key);
        return Arrays.stream(value.split(",")).map(String::trim).collect(Collectors.toUnmodifiableSet());
    }

    static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing snapshot: " + key);
        return value;
    }
}
