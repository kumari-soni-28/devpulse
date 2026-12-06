package com.devpulse.integration;

import com.devpulse.entity.enums.AnalysisProvider;
import com.devpulse.entity.enums.CodeIssueCategory;
import com.devpulse.entity.enums.CodeIssueSeverity;
import com.devpulse.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Parses real output formats emitted by industry static code analysis tools
 * (Checkstyle XML, PMD XML, SpotBugs XML, OWASP Dependency-Check JSON, ESLint JSON, PMD CPD XML).
 */
@Component
public class StaticAnalysisReportParser {

    private final ObjectMapper objectMapper;

    public StaticAnalysisReportParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedReport parse(AnalysisProvider tool, String rawPayload, Integer linesOfCode, String languageOverride) {
        if (tool == null || tool == AnalysisProvider.SONARQUBE || tool == AnalysisProvider.SONARCLOUD || tool == AnalysisProvider.MANUAL) {
            throw new BadRequestException("Unsupported static analysis tool for report import: " + tool);
        }
        if (!StringUtils.hasText(rawPayload)) {
            throw new BadRequestException("Analysis report payload must not be empty");
        }
        if (rawPayload.length() > 2_000_000) {
            throw new BadRequestException("Analysis report payload exceeds 2 MB limit");
        }

        return switch (tool) {
            case CHECKSTYLE -> parseCheckstyleXml(rawPayload, linesOfCode, languageOverride);
            case PMD -> parsePmdXml(rawPayload, linesOfCode, languageOverride);
            case SPOTBUGS -> parseSpotBugsXml(rawPayload, linesOfCode, languageOverride);
            case OWASP_DEPENDENCY_CHECK -> parseOwaspDependencyCheckJson(rawPayload, linesOfCode, languageOverride);
            case ESLINT -> parseEslintJson(rawPayload, linesOfCode, languageOverride);
            case CPD -> parseCpdXml(rawPayload, linesOfCode, languageOverride);
            default -> throw new BadRequestException("Unsupported analysis tool: " + tool);
        };
    }

    private ParsedReport parseCheckstyleXml(String xml, Integer linesOfCode, String languageOverride) {
        Document doc = parseSecureXml(xml);
        if (!"checkstyle".equalsIgnoreCase(doc.getDocumentElement().getTagName())) {
            throw new BadRequestException("Invalid Checkstyle XML report: root element must be <checkstyle>");
        }
        List<ParsedIssue> issues = new ArrayList<>();
        NodeList fileNodes = doc.getElementsByTagName("file");
        for (int i = 0; i < fileNodes.getLength(); i++) {
            Element fileEl = (Element) fileNodes.item(i);
            String fileName = fileEl.getAttribute("name");
            NodeList errorNodes = fileEl.getElementsByTagName("error");
            for (int j = 0; j < errorNodes.getLength(); j++) {
                Element err = (Element) errorNodes.item(j);
                Integer line = parseInt(err.getAttribute("line"));
                String sevRaw = err.getAttribute("severity");
                String msg = err.getAttribute("message");
                String rule = err.getAttribute("source");
                CodeIssueSeverity severity = switch (sevRaw.toLowerCase(Locale.ROOT)) {
                    case "error" -> CodeIssueSeverity.HIGH;
                    case "warning" -> CodeIssueSeverity.MEDIUM;
                    default -> CodeIssueSeverity.LOW;
                };
                String title = StringUtils.hasText(msg) ? msg : "Checkstyle violation";
                issues.add(new ParsedIssue(
                    fingerprint("CHECKSTYLE", rule, fileName, line, title),
                    rule,
                    truncate(title, 255),
                    truncate(msg, 4000),
                    truncate(fileName, 500),
                    line,
                    resolveLanguage(languageOverride, fileName, "Java"),
                    CodeIssueCategory.STYLE,
                    severity
                ));
            }
        }
        return buildReport(AnalysisProvider.CHECKSTYLE, issues, null, null, linesOfCode, resolveLanguage(languageOverride, null, "Java"));
    }

    private ParsedReport parsePmdXml(String xml, Integer linesOfCode, String languageOverride) {
        Document doc = parseSecureXml(xml);
        if (!"pmd".equalsIgnoreCase(doc.getDocumentElement().getTagName())) {
            throw new BadRequestException("Invalid PMD XML report: root element must be <pmd>");
        }
        List<ParsedIssue> issues = new ArrayList<>();
        NodeList fileNodes = doc.getElementsByTagName("file");
        for (int i = 0; i < fileNodes.getLength(); i++) {
            Element fileEl = (Element) fileNodes.item(i);
            String fileName = fileEl.getAttribute("name");
            NodeList violations = fileEl.getElementsByTagName("violation");
            for (int j = 0; j < violations.getLength(); j++) {
                Element v = (Element) violations.item(j);
                Integer line = parseInt(v.getAttribute("beginline"));
                String rule = v.getAttribute("rule");
                String ruleset = v.getAttribute("ruleset");
                int priority = parseIntOrDefault(v.getAttribute("priority"), 3);
                String msg = v.getTextContent() != null ? v.getTextContent().trim() : "PMD rule violation: " + rule;
                CodeIssueSeverity severity = switch (priority) {
                    case 1 -> CodeIssueSeverity.CRITICAL;
                    case 2 -> CodeIssueSeverity.HIGH;
                    case 3 -> CodeIssueSeverity.MEDIUM;
                    case 4 -> CodeIssueSeverity.LOW;
                    default -> CodeIssueSeverity.INFORMATIONAL;
                };
                CodeIssueCategory category = (ruleset != null && ruleset.toLowerCase(Locale.ROOT).contains("security"))
                    ? CodeIssueCategory.VULNERABILITY
                    : (ruleset != null && ruleset.toLowerCase(Locale.ROOT).contains("error")
                        ? CodeIssueCategory.BUG
                        : CodeIssueCategory.CODE_SMELL);
                issues.add(new ParsedIssue(
                    fingerprint("PMD", rule, fileName, line, msg),
                    rule,
                    truncate(StringUtils.hasText(msg) ? msg : "PMD: " + rule, 255),
                    truncate(msg, 4000),
                    truncate(fileName, 500),
                    line,
                    resolveLanguage(languageOverride, fileName, "Java"),
                    category,
                    severity
                ));
            }
        }
        return buildReport(AnalysisProvider.PMD, issues, null, null, linesOfCode, resolveLanguage(languageOverride, null, "Java"));
    }

    private ParsedReport parseSpotBugsXml(String xml, Integer linesOfCode, String languageOverride) {
        Document doc = parseSecureXml(xml);
        if (!"BugCollection".equalsIgnoreCase(doc.getDocumentElement().getTagName())) {
            throw new BadRequestException("Invalid SpotBugs XML report: root element must be <BugCollection>");
        }
        List<ParsedIssue> issues = new ArrayList<>();
        NodeList bugNodes = doc.getElementsByTagName("BugInstance");
        for (int i = 0; i < bugNodes.getLength(); i++) {
            Element bug = (Element) bugNodes.item(i);
            String type = bug.getAttribute("type");
            String catAttr = bug.getAttribute("category");
            int priority = parseIntOrDefault(bug.getAttribute("priority"), 2);
            String shortMsg = firstChildText(bug, "ShortMessage");
            String longMsg = firstChildText(bug, "LongMessage");
            Element sourceLine = firstChildElement(bug, "SourceLine");
            String filePath = sourceLine != null ? sourceLine.getAttribute("sourcepath") : null;
            if (!StringUtils.hasText(filePath) && sourceLine != null) {
                filePath = sourceLine.getAttribute("classname");
            }
            Integer line = sourceLine != null ? parseInt(sourceLine.getAttribute("start")) : null;

            CodeIssueSeverity severity = switch (priority) {
                case 1 -> CodeIssueSeverity.HIGH;
                case 2 -> CodeIssueSeverity.MEDIUM;
                default -> CodeIssueSeverity.LOW;
            };
            if ("SECURITY".equalsIgnoreCase(catAttr) && severity == CodeIssueSeverity.HIGH) {
                severity = CodeIssueSeverity.CRITICAL;
            }
            CodeIssueCategory category = "SECURITY".equalsIgnoreCase(catAttr)
                ? CodeIssueCategory.VULNERABILITY
                : ("STYLE".equalsIgnoreCase(catAttr) || "DODGY_CODE".equalsIgnoreCase(catAttr)
                    ? CodeIssueCategory.CODE_SMELL
                    : CodeIssueCategory.BUG);
            String title = StringUtils.hasText(shortMsg) ? shortMsg : ("SpotBugs: " + type);
            String desc = StringUtils.hasText(longMsg) ? longMsg : title;

            issues.add(new ParsedIssue(
                fingerprint("SPOTBUGS", type, filePath, line, title),
                type,
                truncate(title, 255),
                truncate(desc, 4000),
                truncate(filePath, 500),
                line,
                resolveLanguage(languageOverride, filePath, "Java"),
                category,
                severity
            ));
        }
        return buildReport(AnalysisProvider.SPOTBUGS, issues, null, null, linesOfCode, resolveLanguage(languageOverride, null, "Java"));
    }

    private ParsedReport parseOwaspDependencyCheckJson(String json, Integer linesOfCode, String languageOverride) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid OWASP Dependency-Check JSON report");
        }
        JsonNode deps = root.path("dependencies");
        if (!deps.isArray()) {
            throw new BadRequestException("Invalid OWASP Dependency-Check JSON: missing 'dependencies' array");
        }
        List<ParsedIssue> issues = new ArrayList<>();
        for (JsonNode dep : deps) {
            String fileName = dep.path("fileName").asText("dependency");
            String filePath = dep.path("filePath").asText(fileName);
            JsonNode vulns = dep.path("vulnerabilities");
            if (!vulns.isArray()) continue;
            for (JsonNode v : vulns) {
                String cve = v.path("name").asText("CVE-UNKNOWN");
                String sevRaw = v.path("severity").asText("MEDIUM");
                String desc = v.path("description").asText("Vulnerable dependency: " + fileName);
                CodeIssueSeverity severity = mapGenericSeverity(sevRaw);
                String title = cve + " in " + fileName;
                issues.add(new ParsedIssue(
                    fingerprint("OWASP_DEPENDENCY_CHECK", cve, fileName, null, title),
                    cve,
                    truncate(title, 255),
                    truncate(desc, 4000),
                    truncate(filePath, 500),
                    null,
                    resolveLanguage(languageOverride, filePath, "Dependency"),
                    CodeIssueCategory.DEPENDENCY,
                    severity
                ));
            }
        }
        return buildReport(AnalysisProvider.OWASP_DEPENDENCY_CHECK, issues, null, null, linesOfCode, resolveLanguage(languageOverride, null, null));
    }

    private ParsedReport parseEslintJson(String json, Integer linesOfCode, String languageOverride) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid ESLint JSON report");
        }
        if (!root.isArray()) {
            throw new BadRequestException("Invalid ESLint JSON report: root must be a JSON array");
        }
        List<ParsedIssue> issues = new ArrayList<>();
        for (JsonNode fileNode : root) {
            String filePath = fileNode.path("filePath").asText("");
            JsonNode messages = fileNode.path("messages");
            if (!messages.isArray()) continue;
            for (JsonNode msgNode : messages) {
                String ruleId = msgNode.path("ruleId").asText("eslint-rule");
                int sevNum = msgNode.path("severity").asInt(1);
                String msg = msgNode.path("message").asText("ESLint finding");
                Integer line = msgNode.hasNonNull("line") ? msgNode.path("line").asInt() : null;
                CodeIssueSeverity severity = sevNum >= 2 ? CodeIssueSeverity.HIGH : CodeIssueSeverity.MEDIUM;
                CodeIssueCategory category = (ruleId != null && ruleId.toLowerCase(Locale.ROOT).contains("security"))
                    ? CodeIssueCategory.VULNERABILITY
                    : (sevNum >= 2 ? CodeIssueCategory.BUG : CodeIssueCategory.CODE_SMELL);
                issues.add(new ParsedIssue(
                    fingerprint("ESLINT", ruleId, filePath, line, msg),
                    ruleId,
                    truncate(msg, 255),
                    truncate(msg, 4000),
                    truncate(filePath, 500),
                    line,
                    resolveLanguage(languageOverride, filePath, "JavaScript"),
                    category,
                    severity
                ));
            }
        }
        return buildReport(AnalysisProvider.ESLINT, issues, null, null, linesOfCode, resolveLanguage(languageOverride, null, "JavaScript"));
    }

    private ParsedReport parseCpdXml(String xml, Integer linesOfCode, String languageOverride) {
        Document doc = parseSecureXml(xml);
        if (!"pmd-cpd".equalsIgnoreCase(doc.getDocumentElement().getTagName())) {
            throw new BadRequestException("Invalid CPD XML report: root element must be <pmd-cpd>");
        }
        List<ParsedIssue> issues = new ArrayList<>();
        NodeList duplications = doc.getElementsByTagName("duplication");
        int totalDuplicatedLines = 0;
        for (int i = 0; i < duplications.getLength(); i++) {
            Element dup = (Element) duplications.item(i);
            int lines = parseIntOrDefault(dup.getAttribute("lines"), 0);
            int tokens = parseIntOrDefault(dup.getAttribute("tokens"), 0);
            NodeList files = dup.getElementsByTagName("file");
            String firstPath = files.getLength() > 0 ? ((Element) files.item(0)).getAttribute("path") : "unknown";
            Integer firstLine = files.getLength() > 0 ? parseInt(((Element) files.item(0)).getAttribute("line")) : null;
            int occurrences = Math.max(1, files.getLength());
            totalDuplicatedLines += lines * occurrences;

            StringBuilder desc = new StringBuilder("Duplicated block of ").append(lines)
                .append(" lines (").append(tokens).append(" tokens) across ").append(occurrences).append(" location(s): ");
            for (int f = 0; f < files.getLength(); f++) {
                Element fe = (Element) files.item(f);
                if (f > 0) desc.append(", ");
                desc.append(fe.getAttribute("path")).append(":").append(fe.getAttribute("line"));
            }
            CodeIssueSeverity severity = lines >= 50 ? CodeIssueSeverity.HIGH : (lines >= 20 ? CodeIssueSeverity.MEDIUM : CodeIssueSeverity.LOW);
            String title = "Code duplication (" + lines + " lines) in " + shortenFileName(firstPath);
            issues.add(new ParsedIssue(
                fingerprint("CPD", "duplication-" + lines + "-" + tokens, firstPath, firstLine, title),
                "cpd:duplication",
                truncate(title, 255),
                truncate(desc.toString(), 4000),
                truncate(firstPath, 500),
                firstLine,
                resolveLanguage(languageOverride, firstPath, null),
                CodeIssueCategory.DUPLICATION,
                severity
            ));
        }
        Double dupPct = (linesOfCode != null && linesOfCode > 0)
            ? Math.min(100.0, Math.round((totalDuplicatedLines * 10000.0) / linesOfCode) / 100.0)
            : null;
        return buildReport(AnalysisProvider.CPD, issues, dupPct, totalDuplicatedLines, linesOfCode, resolveLanguage(languageOverride, null, null));
    }

    private ParsedReport buildReport(
            AnalysisProvider tool,
            List<ParsedIssue> issues,
            Double duplicationPercentage,
            Integer duplicatedLines,
            Integer linesOfCode,
            String language
    ) {
        int bugs = 0;
        int vulnerabilities = 0;
        int smells = 0;
        int critical = 0;
        int high = 0;
        int medium = 0;
        int low = 0;
        int info = 0;

        for (ParsedIssue issue : issues) {
            switch (issue.category()) {
                case BUG -> bugs++;
                case VULNERABILITY, DEPENDENCY, SECURITY_HOTSPOT -> vulnerabilities++;
                case CODE_SMELL, STYLE, DUPLICATION -> smells++;
            }
            switch (issue.severity()) {
                case CRITICAL -> critical++;
                case HIGH -> high++;
                case MEDIUM -> medium++;
                case LOW -> low++;
                case INFORMATIONAL -> info++;
            }
        }

        return new ParsedReport(
            tool,
            language,
            issues.size(),
            bugs,
            vulnerabilities,
            smells,
            critical,
            high,
            medium,
            low,
            info,
            duplicationPercentage,
            duplicatedLines,
            linesOfCode,
            issues
        );
    }

    private Document parseSecureXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (Exception ex) {
            throw new BadRequestException("Malformed or unsafe XML analysis report");
        }
    }

    private CodeIssueSeverity mapGenericSeverity(String raw) {
        return switch (raw.toUpperCase(Locale.ROOT)) {
            case "CRITICAL", "BLOCKER" -> CodeIssueSeverity.CRITICAL;
            case "HIGH", "MAJOR" -> CodeIssueSeverity.HIGH;
            case "MEDIUM", "MODERATE" -> CodeIssueSeverity.MEDIUM;
            case "INFO", "INFORMATIONAL" -> CodeIssueSeverity.INFORMATIONAL;
            default -> CodeIssueSeverity.LOW;
        };
    }

    private String resolveLanguage(String override, String filePath, String fallback) {
        if (StringUtils.hasText(override)) {
            return override.trim();
        }
        if (StringUtils.hasText(filePath)) {
            String lower = filePath.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".java")) return "Java";
            if (lower.endsWith(".js") || lower.endsWith(".jsx")) return "JavaScript";
            if (lower.endsWith(".ts") || lower.endsWith(".tsx")) return "TypeScript";
            if (lower.endsWith(".py")) return "Python";
            if (lower.endsWith(".go")) return "Go";
            if (lower.endsWith(".sql")) return "SQL";
        }
        return fallback;
    }

    private String firstChildText(Element parent, String tag) {
        Element el = firstChildElement(parent, tag);
        return el != null && el.getTextContent() != null ? el.getTextContent().trim() : null;
    }

    private Element firstChildElement(Element parent, String tag) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (n instanceof Element el && tag.equalsIgnoreCase(el.getTagName())) {
                return el;
            }
        }
        return null;
    }

    private Integer parseInt(String val) {
        if (!StringUtils.hasText(val)) return null;
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private int parseIntOrDefault(String val, int def) {
        Integer parsed = parseInt(val);
        return parsed != null ? parsed : def;
    }

    private String shortenFileName(String path) {
        if (!StringUtils.hasText(path)) return "unknown";
        int idx = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return idx >= 0 && idx + 1 < path.length() ? path.substring(idx + 1) : path;
    }

    private String truncate(String val, int max) {
        if (val == null || val.length() <= max) return val;
        return val.substring(0, max);
    }

    private String fingerprint(String tool, String rule, String filePath, Integer line, String title) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String raw = tool + "|" + (rule != null ? rule : "") + "|" + (filePath != null ? filePath : "")
                + "|" + (line != null ? line : "") + "|" + (title != null ? title : "");
            byte[] hash = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            return tool.toLowerCase(Locale.ROOT) + "-" + HexFormat.of().formatHex(hash).substring(0, 24);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to fingerprint issue", ex);
        }
    }

    public record ParsedIssue(
        String externalIssueKey,
        String ruleId,
        String title,
        String description,
        String filePath,
        Integer lineNumber,
        String language,
        CodeIssueCategory category,
        CodeIssueSeverity severity
    ) {
    }

    public record ParsedReport(
        AnalysisProvider tool,
        String language,
        int totalIssues,
        int bugsCount,
        int vulnerabilitiesCount,
        int codeSmellsCount,
        int criticalCount,
        int highCount,
        int mediumCount,
        int lowCount,
        int infoCount,
        Double duplicationPercentage,
        Integer duplicatedLines,
        Integer linesOfCode,
        List<ParsedIssue> issues
    ) {
    }
}
