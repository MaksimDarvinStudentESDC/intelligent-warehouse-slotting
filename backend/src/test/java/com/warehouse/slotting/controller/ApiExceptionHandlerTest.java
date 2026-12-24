package com.warehouse.slotting.controller;

import com.warehouse.slotting.exception.UseCaseException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiExceptionHandlerTest {
    private MockMvc mvc;

    @BeforeEach
    void configure() {
        mvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private ResultActions envelope(ResultActions response, int httpStatus, String code, String path) throws Exception {
        return response.andExpect(status().is(httpStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.status").value(httpStatus))
                .andExpect(jsonPath("$.error").isString())
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors").isArray())
                .andExpect(jsonPath("$.requestId").isString());
    }

    @ParameterizedTest
    @CsvSource({"INVALID_INPUT,400", "NOT_FOUND,404", "CONFLICT,409"})
    void mapsUseCaseErrorToHttpStatus(UseCaseException.Kind kind, int expectedStatus) throws Exception {
        envelope(mvc.perform(get("/failure/{kind}", kind.name())), expectedStatus, kind.name(),
                "/failure/" + kind.name())
                .andExpect(jsonPath("$.message").value("Use case failed"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(0)));
    }

    @Test
    void validationReportsFieldsWithoutRejectedValues() throws Exception {
        envelope(mvc.perform(post("/failure/validate").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"","quantity":0,"password":"secret7"}
                                """)), 400, "VALIDATION_ERROR", "/failure/validate")
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.message", containsString("name")))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("password"))
                .andExpect(jsonPath("$.fieldErrors[2].field").value("quantity"))
                .andExpect(content().string(not(containsString("secret7"))));
    }

    @Test
    void malformedJsonDoesNotExposeParserDetails() throws Exception {
        envelope(mvc.perform(post("/failure/validate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"secret7\",")), 400, "MALFORMED_REQUEST", "/failure/validate")
                .andExpect(content().string(not(containsString("secret7"))));
    }

    @Test
    void wrongParameterTypeDoesNotEchoValue() throws Exception {
        envelope(mvc.perform(get("/failure/parameter").param("id", "untrusted-value")),
                400, "INVALID_PARAMETER", "/failure/parameter")
                .andExpect(jsonPath("$.fieldErrors[0].field").value("id"))
                .andExpect(content().string(not(containsString("untrusted-value"))));
    }

    @Test
    void missingRequiredParameterIsReported() throws Exception {
        envelope(mvc.perform(get("/failure/parameter")), 400, "MISSING_PARAMETER", "/failure/parameter")
                .andExpect(jsonPath("$.fieldErrors[0].field").value("id"));
    }

    @Test
    void preservesMethodNotAllowedHeader() throws Exception {
        envelope(mvc.perform(post("/failure/parameter")), 405, "METHOD_NOT_ALLOWED", "/failure/parameter")
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("GET")));
    }

    @Test
    void unsupportedContentTypeKeepsHttpStatus() throws Exception {
        envelope(mvc.perform(post("/failure/validate").contentType(MediaType.TEXT_PLAIN)
                        .content("not-json")), 415, "UNSUPPORTED_MEDIA_TYPE", "/failure/validate");
    }

    @Test
    void oversizedMultipartRequestKeeps413() throws Exception {
        envelope(mvc.perform(post("/failure/upload")), 413, "PAYLOAD_TOO_LARGE", "/failure/upload");
    }

    @Test
    void missingMultipartPartUsesSharedEnvelope() throws Exception {
        envelope(mvc.perform(multipart("/failure/required-upload")), 400, "MISSING_PART", "/failure/required-upload")
                .andExpect(jsonPath("$.fieldErrors[0].field").value("file"));
    }

    @Test
    void malformedMultipartUploadDoesNotExposeDetails() throws Exception {
        envelope(mvc.perform(post("/failure/malformed-upload")), 400, "BAD_REQUEST", "/failure/malformed-upload")
                .andExpect(content().string(not(containsString("private-upload-detail"))));
    }

    @Test
    void responseMediaTypeMismatchKeeps406() throws Exception {
        envelope(mvc.perform(get("/only-json").accept(MediaType.TEXT_PLAIN)),
                406, "NOT_ACCEPTABLE", "/only-json");
    }

    @Test
    void directParameterValidationKeeps400() throws Exception {
        envelope(mvc.perform(get("/failure/positive").param("id", "0")),
                400, "VALIDATION_ERROR", "/failure/positive");
    }

    @Test
    void mvcAccessDeniedDoesNotExposeInternalReason() throws Exception {
        envelope(mvc.perform(get("/failure/denied")), 403, "FORBIDDEN", "/failure/denied")
                .andExpect(content().string(not(containsString("private-permission-detail"))));
    }

    @Test
    void mvcAuthenticationFailurePreservesChallenge() throws Exception {
        envelope(mvc.perform(get("/failure/authentication")), 401, "UNAUTHENTICATED", "/failure/authentication")
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().string(not(containsString("private-auth-detail"))));
    }

    @Test
    void explicitServerErrorDoesNotExposeInternalReason() throws Exception {
        envelope(mvc.perform(get("/failure/explicit-server")), 500, "INTERNAL_ERROR", "/failure/explicit-server")
                .andExpect(content().string(not(containsString("private-server-detail"))));
    }

    @Test
    void explicitClientErrorKeepsStatusAndPublicReason() throws Exception {
        envelope(mvc.perform(get("/failure/explicit")), 401, "UNAUTHENTICATED", "/failure/explicit")
                .andExpect(jsonPath("$.message").value("Invalid credentials"));
    }

    @Test
    void unexpectedErrorDoesNotExposeExceptionMessage() throws Exception {
        envelope(mvc.perform(get("/failure/unexpected")), 500, "INTERNAL_ERROR", "/failure/unexpected")
                .andExpect(jsonPath("$.message").value("An unexpected server error occurred."))
                .andExpect(content().string(not(containsString("private-database-detail"))))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @RestController
    static class FailingController {
        record Input(@NotBlank String name, @Positive int quantity, @Size(min = 8) String password) {}

        @GetMapping("/failure/{kind}")
        void fail(@PathVariable UseCaseException.Kind kind) {
            throw new UseCaseException(kind, "Use case failed");
        }

        @PostMapping("/failure/validate")
        void validate(@Valid @RequestBody Input input) {}

        @GetMapping("/failure/parameter")
        void parameter(@RequestParam long id) {}

        @PostMapping("/failure/upload")
        void upload() {
            throw new MaxUploadSizeExceededException(1024);
        }

        @PostMapping("/failure/required-upload")
        void requiredUpload(@RequestPart MultipartFile file) {}

        @PostMapping("/failure/malformed-upload")
        void malformedUpload() {
            throw new MultipartException("private-upload-detail");
        }

        @GetMapping(value = "/only-json", produces = MediaType.APPLICATION_JSON_VALUE)
        Input onlyJson() {
            return new Input("test", 1, null);
        }

        @GetMapping("/failure/positive")
        void positive(@Positive @RequestParam long id) {}

        @GetMapping("/failure/denied")
        void denied() {
            throw new AccessDeniedException("private-permission-detail");
        }

        @GetMapping("/failure/authentication")
        void authentication() {
            throw new BadCredentialsException("private-auth-detail");
        }

        @GetMapping("/failure/explicit-server")
        void explicitServer() {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "private-server-detail");
        }

        @GetMapping("/failure/explicit")
        void explicit() {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        @GetMapping("/failure/unexpected")
        void unexpected() {
            throw new IllegalStateException("private-database-detail");
        }
    }
}
