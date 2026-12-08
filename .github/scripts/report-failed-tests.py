"""Emits GitHub Actions error annotations for failed tests.

Reads the Surefire and invoker XML reports (TEST-*.xml) of all modules and prints one
annotation per failed test (at most MAX_ANNOTATIONS), with the end of
the failure message, so failures can be inspected without the logs.
"""

import glob
import sys
import xml.etree.ElementTree as ET

MAX_ANNOTATIONS = 10
MAX_CHARS = 6000


def escape(text):
    return text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def main():
    count = 0
    reports = glob.glob("*/target/surefire-reports/TEST-*.xml") + glob.glob("*/target/invoker-reports/TEST-*.xml")
    for report in sorted(reports):
        try:
            root = ET.parse(report).getroot()
        except ET.ParseError:
            continue
        for testcase in root.iter("testcase"):
            for kind in ("failure", "error"):
                problem = testcase.find(kind)
                if problem is None:
                    continue
                name = "%s.%s" % (testcase.get("classname"), testcase.get("name"))
                text = (problem.get("message") or "") + "\n" + (problem.text or "")
                text = text[-MAX_CHARS:]
                count += 1
                if count <= MAX_ANNOTATIONS:
                    print("::error title=%s (%s)::%s" % (name, kind, escape(text)))
    print("Failed tests: %d" % count)


if __name__ == "__main__":
    sys.exit(main())
