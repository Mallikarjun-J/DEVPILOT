package devPilot.backend.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CodeFileFilterTest {

    private final CodeFileFilter filter = new CodeFileFilter();

    @Test
    void skipsIgnoredDirsLockfilesDotfilesAndOversizedFiles() {
        assertFalse(filter.isEligible("node_modules/react/index.js", 100, 10_000));
        assertFalse(filter.isEligible("backend/target/classes/App.java", 100, 10_000));
        assertFalse(filter.isEligible(".git/config", 100, 10_000));
        assertFalse(filter.isEligible("client/package-lock.json", 100, 10_000));
        assertFalse(filter.isEligible("client/.env.local", 100, 10_000));
        assertFalse(filter.isEligible("src/Huge.java", 50_000, 10_000));
    }

    @Test
    void allowsSourceFilesAndSpecialBuildFilenames() {
        assertTrue(filter.isEligible("backend/src/App.java", 100, 10_000));
        assertTrue(filter.isEligible("client/app/page.tsx", 100, 10_000));
        assertTrue(filter.isEligible("Dockerfile", 100, 10_000));
        assertTrue(filter.isEligible("Makefile", 100, 10_000));

        assertEquals("java", filter.detectLanguage("backend/src/App.java"));
        assertEquals("dockerfile", filter.detectLanguage("backend/Dockerfile"));
        assertEquals("makefile", filter.detectLanguage("Makefile"));
    }
}
