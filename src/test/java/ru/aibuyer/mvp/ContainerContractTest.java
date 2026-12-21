package ru.aibuyer.mvp;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContainerContractTest {
    @Test
    void excludesLocalSecretsFromDockerContext() throws Exception {
        var rules = Files.readAllLines(Path.of(".dockerignore"));
        assertTrue(rules.contains(".env.*"), "Exclude local environment overrides");
    }
}
