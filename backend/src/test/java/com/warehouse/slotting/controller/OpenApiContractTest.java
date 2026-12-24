package com.warehouse.slotting.controller;

import com.warehouse.slotting.dto.ApiErrorResponse;
import com.warehouse.slotting.dto.BatchResponse;
import com.warehouse.slotting.dto.UpdateBatchRequest;
import com.warehouse.slotting.service.StockMovementService;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.yaml.snakeyaml.Yaml;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiContractTest {
    private static class Mappings extends RequestMappingHandlerMapping {
        RequestMappingInfo mapping(Method method, Class<?> controller) {
            return getMappingForMethod(method, controller);
        }
    }

    private Map<String, Object> specification() throws IOException {
        try (var stream = getClass().getResourceAsStream("/static/openapi.yaml")) {
            return new Yaml().load(stream);
        }
    }

    @Test
    void documentedOperationsMatchControllerMappings() throws Exception {
        var documented = new TreeSet<String>();
        var paths = (Map<?, ?>) specification().get("paths");
        paths.forEach((path, operations) -> {
            for (var method : RequestMethod.values()) {
                if (((Map<?, ?>) operations).containsKey(method.name().toLowerCase(java.util.Locale.ROOT))) {
                    documented.add(method + " " + path);
                }
            }
        });

        var scan = new ClassPathScanningCandidateComponentProvider(false);
        scan.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        var mappings = new Mappings();
        var actual = new TreeSet<String>();
        for (var bean : scan.findCandidateComponents("com.warehouse.slotting")) {
            var type = Class.forName(bean.getBeanClassName());
            // Test fixtures can also declare controllers. Scan only compiled application classes.
            if (!type.getProtectionDomain().getCodeSource().equals(
                    CatalogController.class.getProtectionDomain().getCodeSource())) continue;
            for (var method : type.getDeclaredMethods()) {
                var info = mappings.mapping(method, type);
                if (info == null) continue;
                for (String pattern : info.getPatternValues()) {
                    // Spring constrains the CSV type with a regex inside the path variable.
                    var path = pattern.replaceAll("\\{(\\w+):[^}]+}", "{$1}");
                    for (var verb : info.getMethodsCondition().getMethods()) {
                        actual.add(verb + " " + path);
                    }
                }
            }
        }
        assertThat(documented).isNotEmpty().containsExactlyElementsOf(actual);
    }

    @Test
    void batchAndMovementSchemasMatchRecordFields() throws IOException {
        var schemas = (Map<?, ?>) ((Map<?, ?>) specification().get("components")).get("schemas");
        checkFields(schemas, "CompatibilityGroupResponse", com.warehouse.slotting.dto.CompatibilityGroupResponse.class);
        checkFields(schemas, "BatchResponse", BatchResponse.class);
        checkFields(schemas, "UpdateBatchRequest", UpdateBatchRequest.class);
        checkFields(schemas, "MovementFilterOptions", StockMovementService.FilterOptions.class);
        checkFields(schemas, "MovementFilterOption", StockMovementService.FilterOption.class);
    }

    @Test
    void allDocumentedErrorsUseTheSharedEnvelope() throws IOException {
        var spec = specification();
        var components = (Map<?, ?>) spec.get("components");
        var schemas = (Map<?, ?>) components.get("schemas");
        checkFields(schemas, "ApiErrorResponse", ApiErrorResponse.class);
        checkFields(schemas, "ApiFieldError", ApiErrorResponse.FieldError.class);
        var sharedResponses = (Map<?, ?>) components.get("responses");
        var paths = (Map<?, ?>) spec.get("paths");
        paths.forEach((path, operations) -> ((Map<?, ?>) operations).forEach((method, definition) -> {
            if (!(definition instanceof Map<?, ?> operation)
                    || !(operation.get("responses") instanceof Map<?, ?> responses)) return;
            assertThat(responses.containsKey("500")).as("%s %s has a documented 500", method, path).isTrue();
            responses.forEach((status, response) -> {
                if (!status.toString().matches("[45]\\d{2}")) return;
                var resolved = (Map<?, ?>) response;
                if (resolved.containsKey("$ref")) {
                    var ref = resolved.get("$ref").toString();
                    resolved = (Map<?, ?>) sharedResponses.get(ref.substring(ref.lastIndexOf('/') + 1));
                }
                var content = (Map<?, ?>) resolved.get("content");
                var json = (Map<?, ?>) content.get("application/json");
                var schema = (Map<?, ?>) json.get("schema");
                assertThat(schema.get("$ref")).as("%s %s %s", method, path, status)
                        .isEqualTo("#/components/schemas/ApiErrorResponse");
            });
        }));
    }

    private void checkFields(Map<?, ?> schemas, String name, Class<?> record) {
        var properties = (Map<?, ?>) ((Map<?, ?>) schemas.get(name)).get("properties");
        assertThat(properties.keySet().stream().map(Object::toString).toList()).as(name)
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(record.getRecordComponents())
                        .map(RecordComponent::getName).toList());
    }
}
