package de.upb.ra;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.github.mauricioaniche.ck.CK;
import com.github.mauricioaniche.ck.CKClassResult;
import com.github.mauricioaniche.ck.CKNotifier;
import de.upb.ra.methofSigUtil.SootMethodSignatureParser;
import lombok.Data;
import lombok.val;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

public class SoftwareMetricsExtractor {
    private static final HashMap<String, Integer> cboModified = new HashMap<>();
    private static final HashMap<String, Integer> rfc = new HashMap<>();
    private static final HashMap<String, Integer> retQty = new HashMap<>();
    private static final HashMap<String, Integer> loopQty = new HashMap<>();
    private static final HashMap<String, Integer> tryCatchQty = new HashMap<>();
    private static final HashMap<String, Integer> parenExpQty = new HashMap<>();
    private static final HashMap<String, Integer> strLiteralsQty = new HashMap<>();
    private static final HashMap<String, Integer> numberQty = new HashMap<>();
    private static final HashMap<String, Integer> mathOpQty = new HashMap<>();
    private static final HashMap<String, Integer> nestedBlockQty = new HashMap<>();
    private static final HashMap<String, Integer> uniqueWordsQty = new HashMap<>();
    private static final HashMap<String, Integer> logStmtQty = new HashMap<>();

    private static Set<String> getAllMethods() throws IOException {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        return new HashSet<>(mapper.readValue(new File("all_methods.yaml"), new TypeReference<List<String>>() { }));
    }

    @Data
    private static class MethodSearchResult {
        private final boolean status;
        private final String methodSignature;
    }

    private static List<String> getSortedListFromMapInteger(Map<String, Integer> map) {
        return map.entrySet()
                .stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .map(Map.Entry::getKey)  // only take the key
                .collect(Collectors.toList()); // keep order
    }

    public static String extractBracketedContent(String input) {
        int start = input.indexOf('[');
        if (start == -1) return null;

        int bracketCount = 1;
        int i = start + 1;
        while (i < input.length() && bracketCount > 0) {
            char c = input.charAt(i);
            if (c == '[') bracketCount++;
            else if (c == ']') bracketCount--;
            i++;
        }

        return (bracketCount == 0) ? input.substring(start + 1, i - 1) : null;
    }


    private static MethodSearchResult getMethod(Set<String> allMethods, String className, String methodName, int paramCount) {
        String methodSig = null;
        Set<String> duplicatedSigs = new HashSet<>();

        String params = "";
        var pureMethodName = methodName.split("/")[0];

        if (className.split("\\.")[className.split("\\.").length - 1].equals(pureMethodName)) {
            pureMethodName = "<init>";
        }

        if (methodName.split("/").length > 1) {
            if (methodName.split("/")[1].strip().equals("0")) {
                params = "";
            } else {
                params = extractBracketedContent(methodName.split("/")[1].strip());
            }
        }

        for (val method : allMethods) {
            val sigParser = new SootMethodSignatureParser(method);

            if (sigParser.getClassName().equals(className) &&
                    sigParser.getMethodName().equals(pureMethodName) &&
                    sigParser.getParametersType().length == paramCount &&
                    String.join(",", sigParser.getParametersType()).equals(params)) {
                if (methodSig != null) {
                    System.out.println("Duplicates found for the method: " + className + "." + methodName);
                    duplicatedSigs.add(sigParser.getClassName() + ": " + sigParser.getReturnType() + " " + sigParser.getMethodName() + "(" + String.join(",", sigParser.getParametersType()) + ")");
                    System.out.println("Testing");
                } else {
                    methodSig = sigParser.getClassName() + ": " + sigParser.getReturnType() + " " + sigParser.getMethodName() + "(" + String.join(",", sigParser.getParametersType()) + ")";
                    duplicatedSigs.add(sigParser.getClassName() + ": " + sigParser.getReturnType() + " " + sigParser.getMethodName() + "(" + String.join(",", sigParser.getParametersType()) + ")");
                }
            }
        }

        if (duplicatedSigs.size() > 1) {
            System.out.println("Duplicated method: " + className + "." + methodName);

            for (String duplicatedSig : duplicatedSigs) {
                System.out.println("is this the method?\n" + duplicatedSig);

                val confirm = new Scanner(System.in).nextLine();

                if (confirm.toLowerCase().equals("y")) {
                    methodSig = duplicatedSig;
                }
            }
        }

        if (methodSig == null) {
            return new MethodSearchResult(false, null);
        } else {
            return new MethodSearchResult(true, methodSig);
        }
    }

    private static void saveMetrics(List<String> sortedMethods, File outputDir, String relativePath) throws IOException {
        File outFile = new File(outputDir, relativePath);
        outFile.getParentFile().mkdirs();
        new ObjectMapper(new YAMLFactory()).writeValue(outFile, sortedMethods);
    }

    public static void run(File projectPath, File outputPath) throws IOException {
        val allMethods = getAllMethods();

        new CK().calculate(projectPath.getAbsolutePath(), new CKNotifier() {
            @Override
            public void notify(CKClassResult classResult) {
                classResult.getMethods().forEach(method -> {
                    val searchRes = getMethod(allMethods, classResult.getClassName(), method.getMethodName(), method.getParametersQty());

                    if (searchRes.status) {
                        // cbo.put(searchRes.methodSignature, method.getCbo());
                        cboModified.put(searchRes.methodSignature, method.getCboModified());
                        rfc.put(searchRes.methodSignature, method.getRfc());
                        retQty.put(searchRes.methodSignature, method.getReturnQty());
                        loopQty.put(searchRes.methodSignature, method.getLoopQty());
                        tryCatchQty.put(searchRes.methodSignature, method.getTryCatchQty());
                        parenExpQty.put(searchRes.methodSignature, method.getParenthesizedExpsQty());
                        strLiteralsQty.put(searchRes.methodSignature, method.getStringLiteralsQty());
                        numberQty.put(searchRes.methodSignature, method.getNumbersQty());
                        mathOpQty.put(searchRes.methodSignature, method.getMathOperationsQty());
                        nestedBlockQty.put(searchRes.methodSignature, method.getMaxNestedBlocks());
                        uniqueWordsQty.put(searchRes.methodSignature, method.getUniqueWordsQty());
                        logStmtQty.put(searchRes.methodSignature, method.getLogStatementsQty());
                    } else {
                        System.out.println("Could not find method: " + classResult.getClassName() + "." + method.getMethodName());
                    }
                });
            }
        });

        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(cboModified)), outputPath, "cbo_modified.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(rfc)), outputPath, "rfc.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(retQty)), outputPath, "ret_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(loopQty)), outputPath, "loop_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(tryCatchQty)), outputPath, "try_catch_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(parenExpQty)), outputPath, "paren_exp_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(strLiteralsQty)), outputPath, "str_literals_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(numberQty)), outputPath, "number_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(mathOpQty)), outputPath, "math_op_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(nestedBlockQty)), outputPath, "nested_block_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(uniqueWordsQty)), outputPath, "unique_words_qty.yml");
        saveMetrics(getSortedListFromMapInteger(filterZerosInIntMap(logStmtQty)), outputPath, "log_stmt_qty.yml");
    }

    private static Map<String, Integer> filterZerosInIntMap(Map<String, Integer> map) {
        return map.entrySet().stream()
                .filter(entry -> entry.getValue() != 0)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}