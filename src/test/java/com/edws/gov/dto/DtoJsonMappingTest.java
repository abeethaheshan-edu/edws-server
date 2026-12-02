package com.edws.gov.dto;

import com.edws.gov.dto.impact.ImpactPreviewRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import tools.jackson.databind.exc.InvalidDefinitionException;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DtoJsonMappingTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void everyDtoRecordCanBeReadAndWrittenAsJson() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter((reader, factory) -> "java.lang.Record".equals(reader.getClassMetadata().getSuperClassName()));

        List<String> brokenRecords = new ArrayList<>();
        int checkedRecords = 0;
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.edws.gov.dto")) {
            Class<?> recordType = Class.forName(candidate.getBeanClassName());
            checkedRecords++;
            try {
                Object value = jsonMapper.readValue("{}", recordType);
                jsonMapper.writeValueAsString(value);
            } catch (RuntimeException problem) {
                if (problem instanceof InvalidDefinitionException definitionProblem) {
                    brokenRecords.add(recordType.getSimpleName() + ": " + definitionProblem.getOriginalMessage());
                }
            }
        }

        assertThat(checkedRecords).isPositive();
        assertThat(brokenRecords).isEmpty();
    }

    @Test
    void impactPreviewRequestReadsAnIslandWideRequest() {
        ImpactPreviewRequest request = jsonMapper.readValue("{\"islandWide\":true}", ImpactPreviewRequest.class);

        assertThat(request.coversWholeIsland()).isTrue();
        assertThat(request.boundary()).isNull();
    }

    @Test
    void impactPreviewRequestReadsABoundary() {
        ImpactPreviewRequest request = jsonMapper.readValue(
                "{\"boundary\":[{\"lat\":7.1,\"lng\":80.1},{\"lat\":7.2,\"lng\":80.1},{\"lat\":7.2,\"lng\":80.2}]}",
                ImpactPreviewRequest.class);

        assertThat(request.coversWholeIsland()).isFalse();
        assertThat(request.boundary()).hasSize(3);
    }
}
