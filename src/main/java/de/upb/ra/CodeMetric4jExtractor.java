package de.upb.ra;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import de.upb.ra.methofSigUtil.SootMethodSignatureParser;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;

public class CodeMetric4jExtractor {

    // -------------------------------------------------------------------------
    // Entry point
    // -------------------------------------------------------------------------

    public static void run(File projectPath, File outputPath, File cm4jExecutable) throws Exception {
        File xmlOutput = Files.createTempFile("codemetric4j_", ".xml").toFile();
        xmlOutput.deleteOnExit();

        System.out.println("Creating XML output file: " + xmlOutput.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(
                cm4jExecutable.getAbsolutePath(),
                projectPath.getAbsolutePath(),
                "--output", xmlOutput.getAbsolutePath()
        );
        pb.redirectErrorStream(true);
        Process process = pb.start();
        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new RuntimeException("codemetric4j exited with code " + exitCode);
        }

        Set<String> allMethods = loadAllMethods();
        parseAndSave(xmlOutput, outputPath, allMethods);
    }

    // -------------------------------------------------------------------------
    // XML parsing & metric collection
    // -------------------------------------------------------------------------

    private static void parseAndSave(File xmlFile, File outputPath, Set<String> allMethods) throws Exception {
        HashMap<String, Integer> tloc   = new HashMap<>();
        HashMap<String, Integer> vg     = new HashMap<>();
        HashMap<String, Integer> nop    = new HashMap<>();
        HashMap<String, Integer> nbd    = new HashMap<>();
        HashMap<String, Integer> fout   = new HashMap<>();
        HashMap<String, Integer> fin    = new HashMap<>();
        HashMap<String, Integer> si     = new HashMap<>();
        HashMap<String, Integer> ioVars = new HashMap<>();
        HashMap<String, Float>   di     = new HashMap<>();
        HashMap<String, Float>   ci     = new HashMap<>();
        HashMap<String, Integer> ncomp  = new HashMap<>();
        HashMap<String, Integer> nvar   = new HashMap<>();
        HashMap<String, Integer> mclc   = new HashMap<>();
        HashMap<String, Float>   katz   = new HashMap<>();

        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile);
        doc.getDocumentElement().normalize();

        // Iterate Package → Classes → Class → Methods → Method to keep package context
        NodeList packages = doc.getElementsByTagName("Package");
        for (int i = 0; i < packages.getLength(); i++) {
            Element pkg = (Element) packages.item(i);
            String packageName = pkg.getAttribute("name");

            Element classesEl = directChild(pkg, "Classes");
            if (classesEl == null) continue;

            NodeList classNodes = classesEl.getChildNodes();
            for (int j = 0; j < classNodes.getLength(); j++) {
                if (classNodes.item(j).getNodeType() != Node.ELEMENT_NODE) continue;
                Element clazz = (Element) classNodes.item(j);
                if (!clazz.getTagName().equals("Class")) continue;

                // cm4j uses "Outer.Inner" for inner classes; Soot uses "Outer$Inner"
                String simpleClassName = clazz.getAttribute("name").replace(".", "$");
                String fqClassName = "default".equals(packageName)
                        ? simpleClassName
                        : packageName + "." + simpleClassName;

                Element methodsEl = directChild(clazz, "Methods");
                if (methodsEl == null) continue;

                NodeList methodNodes = methodsEl.getChildNodes();
                for (int k = 0; k < methodNodes.getLength(); k++) {
                    if (methodNodes.item(k).getNodeType() != Node.ELEMENT_NODE) continue;
                    Element method = (Element) methodNodes.item(k);
                    if (!method.getTagName().equals("Method")) continue;

                    boolean isConstructor = Boolean.parseBoolean(method.getAttribute("constructor"));
                    String cm4jSig = method.getAttribute("name");

                    // Parse cm4j signature to extract method name and param simple types
                    ParsedCm4jSig parsed = parseCm4jSig(cm4jSig, isConstructor);
                    if (parsed == null) continue;

                    // Look up the authoritative Soot signature in all_methods.yaml
                    String sootSig = findInAllMethods(allMethods, fqClassName, parsed.methodName, parsed.paramSimpleTypes);
                    if (sootSig == null) continue;

                    Map<String, String> metrics = directMetrics(method);
                    putInt(tloc,   sootSig, metrics, "TLOC");
                    putInt(vg,     sootSig, metrics, "VG");
                    putInt(nop,    sootSig, metrics, "NOP");
                    putInt(nbd,    sootSig, metrics, "NBD");
                    putInt(fout,   sootSig, metrics, "Fout");
                    putInt(fin,    sootSig, metrics, "Fin");
                    putInt(si,     sootSig, metrics, "Si");
                    putInt(ioVars, sootSig, metrics, "IOVars");
                    putFloat(di,   sootSig, metrics, "Di");
                    putFloat(ci,   sootSig, metrics, "Ci");
                    putInt(ncomp,  sootSig, metrics, "NCOMP");
                    putInt(nvar,   sootSig, metrics, "NVAR");
                    putInt(mclc,   sootSig, metrics, "MCLC");
                    putFloat(katz, sootSig, metrics, "KATZ");
                }
            }
        }

        File outDir = new File(String.valueOf(outputPath));
        outDir.mkdirs();
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());

        save(mapper, outDir, "cm4j_tloc.yml",    sortInt(filterZeroInt(tloc)));
        save(mapper, outDir, "cm4j_vg.yml",      sortInt(filterZeroInt(vg)));
        save(mapper, outDir, "cm4j_nop.yml",     sortInt(filterZeroInt(nop)));
        save(mapper, outDir, "cm4j_nbd.yml",     sortInt(filterZeroInt(nbd)));
        save(mapper, outDir, "cm4j_fout.yml",    sortInt(filterZeroInt(fout)));
        save(mapper, outDir, "cm4j_fin.yml",     sortInt(filterZeroInt(fin)));
        save(mapper, outDir, "cm4j_si.yml",      sortInt(filterZeroInt(si)));
        save(mapper, outDir, "cm4j_io_vars.yml", sortInt(filterZeroInt(ioVars)));
        save(mapper, outDir, "cm4j_di.yml",      sortFloat(filterZeroFloat(di)));
        save(mapper, outDir, "cm4j_ci.yml",      sortFloat(filterZeroFloat(ci)));
        save(mapper, outDir, "cm4j_ncomp.yml",   sortInt(filterZeroInt(ncomp)));
        save(mapper, outDir, "cm4j_nvar.yml",    sortInt(filterZeroInt(nvar)));
        save(mapper, outDir, "cm4j_mclc.yml",    sortInt(filterZeroInt(mclc)));
        save(mapper, outDir, "cm4j_katz.yml",    sortFloat(filterZeroFloat(katz)));
    }

    // -------------------------------------------------------------------------
    // all_methods.yaml lookup (same strategy as SoftwareMetricsExtractor)
    // -------------------------------------------------------------------------

    private static Set<String> loadAllMethods() throws IOException {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        return new HashSet<>(mapper.readValue(new File("all_methods.yaml"),
                new TypeReference<List<String>>() {}));
    }

    /**
     * Finds the authoritative Soot signature in all_methods.yaml by matching
     * class name, method name, and param count. When multiple candidates share
     * the same param count (overloads), disambiguates automatically by comparing
     * the simple (unqualified) type names from the cm4j param list against the
     * simple names of the fully-qualified Soot types — no user interaction needed.
     */
    private static String findInAllMethods(Set<String> allMethods, String fqClassName,
                                            String methodName, String[] cm4jSimpleTypes) {
        List<String> candidates = new ArrayList<>();
        for (String sig : allMethods) {
            SootMethodSignatureParser p = new SootMethodSignatureParser(sig);
            if (!fqClassName.equals(p.getClassName())) continue;
            if (!methodName.equals(p.getMethodName())) continue;
            if (p.getParametersType().length != cm4jSimpleTypes.length) continue;
            candidates.add(sig);
        }

        // Non-static inner class constructors: Soot prepends the enclosing class as a
        // synthetic first parameter that is invisible in source code and therefore not
        // reported by codemetric4j.  When no exact-count match is found for <init> of
        // an inner class, retry treating Soot param count = cm4j count + 1 and compare
        // only the tail parameters (skip the synthetic outer-class first param).
        if (candidates.isEmpty() && "<init>".equals(methodName) && fqClassName.contains("$")) {
            for (String sig : allMethods) {
                SootMethodSignatureParser p = new SootMethodSignatureParser(sig);
                if (!fqClassName.equals(p.getClassName())) continue;
                if (!methodName.equals(p.getMethodName())) continue;
                String[] sootParams = p.getParametersType();
                if (sootParams.length != cm4jSimpleTypes.length + 1) continue;
                // Compare tail (skip synthetic outer-class first param)
                boolean tailMatch = true;
                for (int i = 0; i < cm4jSimpleTypes.length; i++) {
                    if (!simpleNameOf(sootParams[i + 1]).equals(cm4jSimpleTypes[i])) {
                        tailMatch = false; break;
                    }
                }
                if (tailMatch) candidates.add(sig);
            }
        }

        if (candidates.isEmpty()) return null;
        if (candidates.size() == 1) return candidates.get(0);

        // Multiple overloads with same param count — try to pick by simple type match
        List<String> matched = new ArrayList<>();
        for (String sig : candidates) {
            SootMethodSignatureParser p = new SootMethodSignatureParser(sig);
            if (typesMatch(p.getParametersType(), cm4jSimpleTypes)) matched.add(sig);
        }

        if (matched.size() == 1) return matched.get(0);

        // Still ambiguous — skip rather than guess or prompt
        System.out.println("Ambiguous match (skipped): " + fqClassName + "." + methodName
                + " candidates=" + candidates.size());
        return null;
    }

    /** Compares Soot FQ param types against cm4j simple-name param types by simple name. */
    private static boolean typesMatch(String[] sootTypes, String[] cm4jSimpleTypes) {
        for (int i = 0; i < sootTypes.length; i++) {
            if (!simpleNameOf(sootTypes[i]).equals(cm4jSimpleTypes[i])) return false;
        }
        return true;
    }

    /** Returns the unqualified name of a Soot type, preserving array brackets. */
    private static String simpleNameOf(String sootType) {
        if (sootType.endsWith("[]")) return simpleNameOf(sootType.substring(0, sootType.length() - 2)) + "[]";
        int dot = sootType.lastIndexOf('.');
        return dot == -1 ? sootType : sootType.substring(dot + 1);
    }

    // -------------------------------------------------------------------------
    // cm4j method signature parsing
    // -------------------------------------------------------------------------

    private record ParsedCm4jSig(String methodName, String[] paramSimpleTypes) {}

    /**
     * Parses a cm4j method name string of the form:
     *   "[modifiers] returnType methodName(Type name, ...) [throws ...]"
     * and returns the plain method name and the simple (unqualified) param types.
     */
    private static ParsedCm4jSig parseCm4jSig(String cm4jSig, boolean isConstructor) {
        String sig = cm4jSig.trim();

        // Strip throws clause
        int throwsIdx = sig.lastIndexOf(" throws ");
        if (throwsIdx != -1) sig = sig.substring(0, throwsIdx).trim();

        int parenStart = sig.indexOf('(');
        int parenEnd   = sig.lastIndexOf(')');
        if (parenStart == -1 || parenEnd == -1) return null;

        String beforeParen = sig.substring(0, parenStart).trim();
        String paramStr    = sig.substring(parenStart + 1, parenEnd).trim();

        String methodName;
        if (isConstructor) {
            methodName = "<init>";
        } else {
            List<String> tokens = tokenize(beforeParen);
            if (tokens.size() < 2) return null;
            methodName = tokens.get(tokens.size() - 1);
        }

        String[] paramSimpleTypes = extractParamSimpleTypes(paramStr);
        return new ParsedCm4jSig(methodName, paramSimpleTypes);
    }

    /**
     * Extracts simple (unqualified, no generic, no param name) type strings
     * from a cm4j parameter list string like "String urlString, File destination".
     */
    private static String[] extractParamSimpleTypes(String paramStr) {
        if (paramStr.isEmpty()) return new String[0];
        String[] params = splitByComma(paramStr);
        String[] types = new String[params.length];
        for (int i = 0; i < params.length; i++) {
            String t = extractType(params[i].trim()); // "Type" portion only
            // Strip generics
            int lt = t.indexOf('<');
            if (lt != -1) t = t.substring(0, lt);
            // Normalise varargs to array
            if (t.endsWith("...")) t = t.substring(0, t.length() - 3) + "[]";
            types[i] = t;
        }
        return types;
    }

    // -------------------------------------------------------------------------
    // Parsing helpers
    // -------------------------------------------------------------------------

    /** Splits a string by spaces, keeping generic tokens (e.g. "Map<K,V>") intact. */
    private static List<String> tokenize(String s) {
        List<String> tokens = new ArrayList<>();
        int depth = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : s.toCharArray()) {
            if      (c == '<')               { depth++; cur.append(c); }
            else if (c == '>')               { depth--; cur.append(c); }
            else if (c == ' ' && depth == 0) {
                if (cur.length() > 0) { tokens.add(cur.toString()); cur.setLength(0); }
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) tokens.add(cur.toString());
        return tokens;
    }

    /**
     * Splits a parameter list by comma, respecting both generic brackets and
     * parentheses so that annotation arguments like
     * "@RequestParam(value = "x", required = false) String s" are not split.
     */
    private static String[] splitByComma(String paramStr) {
        List<String> result = new ArrayList<>();
        int angleDepth = 0, parenDepth = 0, start = 0;
        for (int i = 0; i < paramStr.length(); i++) {
            char c = paramStr.charAt(i);
            if      (c == '<') angleDepth++;
            else if (c == '>') angleDepth--;
            else if (c == '(') parenDepth++;
            else if (c == ')') parenDepth--;
            else if (c == ',' && angleDepth == 0 && parenDepth == 0) {
                result.add(paramStr.substring(start, i).trim());
                start = i + 1;
            }
        }
        result.add(paramStr.substring(start).trim());
        return result.toArray(new String[0]);
    }

    /**
     * Extracts the type from a parameter token such as "Type name",
     * "Type[] name", "Type... name", or "@Annotation(...) Type name".
     * Tokenises respecting both <> and () depth so annotation arguments
     * are treated as a single token; returns the second-to-last token
     * (the type), skipping any leading @Annotation tokens.
     */
    private static String extractType(String param) {
        param = param.replace("...", "[]");
        List<String> tokens = new ArrayList<>();
        int angleDepth = 0, parenDepth = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : param.toCharArray()) {
            if      (c == '<') { angleDepth++; cur.append(c); }
            else if (c == '>') { angleDepth--; cur.append(c); }
            else if (c == '(') { parenDepth++; cur.append(c); }
            else if (c == ')') { parenDepth--; cur.append(c); }
            else if (c == ' ' && angleDepth == 0 && parenDepth == 0) {
                if (cur.length() > 0) { tokens.add(cur.toString()); cur.setLength(0); }
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) tokens.add(cur.toString());
        // tokens: [@Annotation(...), ..., Type, name] — second-to-last is the type
        if (tokens.size() < 2) return param.trim();
        return tokens.get(tokens.size() - 2);
    }

    /** Returns the first direct child element with the given tag, or null. */
    private static Element directChild(Element parent, String tag) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE
                    && ((Element) child).getTagName().equals(tag)) {
                return (Element) child;
            }
        }
        return null;
    }

    /** Reads only the Metrics element that is a direct child of a Method element. */
    private static Map<String, String> directMetrics(Element methodEl) {
        Map<String, String> result = new HashMap<>();
        Element metricsEl = directChild(methodEl, "Metrics");
        if (metricsEl == null) return result;
        NodeList metricList = metricsEl.getElementsByTagName("Metric");
        for (int i = 0; i < metricList.getLength(); i++) {
            Element m = (Element) metricList.item(i);
            result.put(m.getAttribute("name"), m.getAttribute("value"));
        }
        return result;
    }

    // -------------------------------------------------------------------------
    // Metric map helpers
    // -------------------------------------------------------------------------

    private static void putInt(HashMap<String, Integer> map, String key,
                                Map<String, String> metrics, String name) {
        String val = metrics.get(name);
        if (val != null) map.put(key, (int) Double.parseDouble(val));
    }

    private static void putFloat(HashMap<String, Float> map, String key,
                                  Map<String, String> metrics, String name) {
        String val = metrics.get(name);
        if (val != null) map.put(key, Float.parseFloat(val));
    }

    private static List<String> sortInt(Map<String, Integer> map) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .map(Map.Entry::getKey).collect(Collectors.toList());
    }

    private static List<String> sortFloat(Map<String, Float> map) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Float>comparingByValue(Comparator.reverseOrder()))
                .map(Map.Entry::getKey).collect(Collectors.toList());
    }

    private static Map<String, Integer> filterZeroInt(Map<String, Integer> map) {
        return map.entrySet().stream().filter(e -> e.getValue() != 0)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Map<String, Float> filterZeroFloat(Map<String, Float> map) {
        return map.entrySet().stream().filter(e -> e.getValue() != 0.0f)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static void save(ObjectMapper mapper, File outDir, String filename,
                              List<String> sorted) throws IOException {
        mapper.writeValue(new File(outDir, filename), sorted);
    }
}