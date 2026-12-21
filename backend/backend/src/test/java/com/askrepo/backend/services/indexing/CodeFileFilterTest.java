package com.askrepo.backend.services.indexing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CodeFileFilterTest {

    private static final long MAX_BYTES = 100_000L;

    private final CodeFileFilter filter = new CodeFileFilter();

    @ParameterizedTest(name = "{0} ({1} bytes) -> allowed={2}")
    @CsvSource({
            "src/main/java/App.java, 2000, true",
            "Dockerfile, 300, true",
            "docs/README.md, 1200, true",
            "client/package-lock.json, 5000, false",
            "web/node_modules/lib/index.js, 800, false",
            "public/app.min.js, 800, false",
            "assets/logo.png, 800, false",
            "src/main/java/Huge.java, 100001, false"
    })
    void isAllowed_variousPaths_indexesOnlySourceAndConfigFilesWithinSizeLimit(
            String path, long size, boolean expected) {
        assertThat(filter.isAllowed(path, size, MAX_BYTES)).isEqualTo(expected);
    }
}
