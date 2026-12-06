package com.devpulse.integration;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StaticAnalysisReportParserTest {

    private StaticAnalysisReportParser parser;

    @BeforeEach
    void setUp() {
        parser = new StaticAnalysisReportParser(new ObjectMapper());
    }

    @Test
    void parse_ShouldSupportCheckstylePmdSpotBugsOwaspEslintAndCpd() {
        String checkstyleXml = """
            <checkstyle version="10.12">
              <file name="src/main/java/com/devpulse/App.java">
                <error line="12" severity="error" message="Unused import" source="com.puppycrawl.tools.checkstyle.checks.imports.UnusedImportsCheck"/>
              </file>
            </checkstyle>
            """;
        StaticAnalysisReportParser.ParsedReport cs = parser.parse(AnalysisProvider.CHECKSTYLE, checkstyleXml, null, null);
        assertEquals(1, cs.totalIssues());
        assertEquals(CodeIssueSeverity.HIGH, cs.issues().get(0).severity());
        assertEquals(CodeIssueCategory.STYLE, cs.issues().get(0).category());
        assertEquals("Java", cs.issues().get(0).language());

        String pmdXml = """
            <pmd version="7.0">
              <file name="src/main/java/com/devpulse/Auth.java">
                <violation beginline="40" rule="HardCodedCryptoKey" ruleset="Security" priority="1">Avoid hardcoded crypto key</violation>
              </file>
            </pmd>
            """;
        StaticAnalysisReportParser.ParsedReport pmd = parser.parse(AnalysisProvider.PMD, pmdXml, null, null);
        assertEquals(CodeIssueSeverity.CRITICAL, pmd.issues().get(0).severity());
        assertEquals(CodeIssueCategory.VULNERABILITY, pmd.issues().get(0).category());

        String spotbugsXml = """
            <BugCollection>
              <BugInstance type="NP_NULL_ON_SOME_PATH" priority="1" category="CORRECTNESS">
                <ShortMessage>Possible null pointer dereference</ShortMessage>
                <SourceLine classname="com.devpulse.Parser" sourcepath="src/main/java/com/devpulse/Parser.java" start="27"/>
              </BugInstance>
            </BugCollection>
            """;
        StaticAnalysisReportParser.ParsedReport sb = parser.parse(AnalysisProvider.SPOTBUGS, spotbugsXml, null, null);
        assertEquals(1, sb.bugsCount());
        assertEquals(27, sb.issues().get(0).lineNumber());

        String owaspJson = """
            {
              "dependencies": [
                {
                  "fileName": "spring-web-5.3.0.jar",
                  "vulnerabilities": [
                    {"name": "CVE-2024-0001", "severity": "CRITICAL", "description": "Remote code issue"}
                  ]
                }
              ]
            }
            """;
        StaticAnalysisReportParser.ParsedReport owasp = parser.parse(AnalysisProvider.OWASP_DEPENDENCY_CHECK, owaspJson, null, null);
        assertEquals(1, owasp.vulnerabilitiesCount());
        assertEquals(CodeIssueCategory.DEPENDENCY, owasp.issues().get(0).category());

        String eslintJson = """
            [
              {
                "filePath": "src/pages/Dashboard.jsx",
                "messages": [
                  {"ruleId": "no-unused-vars", "severity": 2, "message": "x is unused", "line": 9}
                ]
              }
            ]
            """;
        StaticAnalysisReportParser.ParsedReport eslint = parser.parse(AnalysisProvider.ESLINT, eslintJson, null, null);
        assertEquals("JavaScript", eslint.issues().get(0).language());
        assertEquals(1, eslint.bugsCount());

        String cpdXml = """
            <pmd-cpd>
              <duplication lines="30" tokens="140">
                <file path="src/main/java/A.java" line="10"/>
                <file path="src/main/java/B.java" line="22"/>
              </duplication>
            </pmd-cpd>
            """;
        StaticAnalysisReportParser.ParsedReport cpd = parser.parse(AnalysisProvider.CPD, cpdXml, 1000, null);
        assertEquals(60, cpd.duplicatedLines());
        assertEquals(6.0, cpd.duplicationPercentage());
    }

    @Test
    void parse_ShouldRejectMalformedOrUnsafeXxeReports() {
        String xxeXml = """
            <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <checkstyle><file name="A.java"><error line="1" message="&xxe;"/></file></checkstyle>
            """;
        assertThrows(BadRequestException.class, () -> parser.parse(AnalysisProvider.CHECKSTYLE, xxeXml, null, null));
        assertThrows(BadRequestException.class, () -> parser.parse(AnalysisProvider.ESLINT, "{not-array", null, null));
        assertThrows(BadRequestException.class, () -> parser.parse(AnalysisProvider.SONARQUBE, "<xml/>", null, null));
    }
}
