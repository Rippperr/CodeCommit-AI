
package com.codecommitai.codechunk.parser;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CodeUnitProcessingConfiguration {

    @Bean
    public JavaSourceParser javaSourceParser() {
        return new JavaSourceParser();
    }

    @Bean
    public CodeUnitExtractor codeUnitExtractor() {
        return new CodeUnitExtractor();
    }

    @Bean
    public CodeUnitSplitter codeUnitSplitter() {
        return new CodeUnitSplitter();
    }
}
