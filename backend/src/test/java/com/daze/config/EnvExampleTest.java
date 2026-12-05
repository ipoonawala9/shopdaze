package com.daze.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** A deploy follows .env.example, so every variable the API reads must be in it. */
class EnvExampleTest {

    @Test
    void everyVariableTheApiReadsIsDocumented() throws Exception {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));
        String example = Files.readString(Path.of("../.env.example"));
        Set<String> read = new TreeSet<>();
        Matcher m = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*)[:}]").matcher(yml);
        while (m.find()) {
            read.add(m.group(1));
        }
        assertThat(read).isNotEmpty();
        Set<String> missing = new TreeSet<>();
        for (String name : read) {
            if (!Pattern.compile("(?m)^" + name + "=").matcher(example).find()) {
                missing.add(name);
            }
        }
        assertThat(missing).as("variables read in application.yml but missing from .env.example").isEmpty();
    }
}
