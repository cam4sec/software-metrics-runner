package de.upb.ra.methofSigUtil;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import lombok.val;

import java.util.regex.Pattern;

@Slf4j
@Getter
public class JavaStyleMethodSignatureParser {
    private String methodName;
    private String className;
    private String returnType;
    private String[] parametersType;

    public JavaStyleMethodSignatureParser(String methodSignature) {
        // Regular expression to match the method signature
        val regex = "^(\\S+)\\s+(\\S+)\\.(\\S+)\\((.*)\\)$";
        val pattern = Pattern.compile(regex);
        val matcher = pattern.matcher(methodSignature);

        if (matcher.find()) {
            // Extract the class name
            this.returnType = matcher.group(1);
            this.className = matcher.group(2);
            this.methodName = matcher.group(3);
            String parametersStr = matcher.group(4);

            this.parametersType = parametersStr.isEmpty() ?
                    new String[0] :
                    parametersStr.split(",\\s*");
        } else {
            log.error("Method signature could not be parsed for " + methodSignature);
        }
    }
}
