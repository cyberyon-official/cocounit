"""Guards on the project's own tests: they use JUnit Jupiter (docs/testing.md)."""
import re
import unittest

from _repo import assert_listed_exactly, counted_sites

# The sample projects (src/test/resources, src/it/samples) keep their own JUnit.
PROJECT_TESTS = ["cocounit-*/src/test/java/**/*.java", "cocounit-core-it/src/main/java/**/*.java",
                 "cocounit-*/src/it/*.groovy", "cocounit-*/src/it/*/*.groovy"]
JUNIT4_IMPORT = re.compile(r"^import\s+(static\s+)?(org\.junit\.(?!jupiter\.|platform\.)|junit\.)", re.M)


class ProjectTests(unittest.TestCase):
    def test_project_tests_use_junit_jupiter(self):
        found = counted_sites(lambda text: len(JUNIT4_IMPORT.findall(text)), PROJECT_TESTS)
        assert_listed_exactly(self, found, [])

    def test_junit4_import_pattern(self):
        for line in ("import org.junit.Test;", "import static org.junit.Assert.assertEquals;",
                     "import junit.framework.TestCase;"):
            self.assertTrue(JUNIT4_IMPORT.search(line), line)
        for line in ("import org.junit.jupiter.api.Test;", "import org.junit.platform.launcher.Launcher;"):
            self.assertFalse(JUNIT4_IMPORT.search(line), line)
