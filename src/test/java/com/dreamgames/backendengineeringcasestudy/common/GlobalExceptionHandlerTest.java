package com.dreamgames.backendengineeringcasestudy.common;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(ErrorProbeController.class)
@Import({GlobalExceptionHandler.class, GlobalExceptionHandlerTest.FixedClockConfig.class})
class GlobalExceptionHandlerTest {

    private static final String NOW = "2026-12-12T10:15:30Z";

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC);
        }
    }

    @Test
    void rejectsBlankBodyFieldWithFieldError() throws Exception {
        perform(json(post("/probe/body"), "{\"name\":\" \"}"), 400, "VALIDATION_FAILED", "/probe/body")
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must not be blank"));
    }

    @Test
    void rejectsNonPositivePathVariableWithFieldError() throws Exception {
        perform(get("/probe/items/0"), 400, "VALIDATION_FAILED", "/probe/items/0")
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("id"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be greater than 0"));
    }

    @Test
    void reportsPathAndBodyErrorsTogether() throws Exception {
        perform(json(post("/probe/items/-1"), "{\"name\":\"\"}"), 400, "VALIDATION_FAILED", "/probe/items/-1")
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("id", "name")));
    }

    @Test
    void rejectsPathVariableOfWrongType() throws Exception {
        perform(get("/probe/items/abc"), 400, "VALIDATION_FAILED", "/probe/items/abc")
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("id"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("has an invalid value"));
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        perform(json(post("/probe/body"), "{bad json"), 400, "VALIDATION_FAILED", "/probe/body")
                .andExpect(jsonPath("$.message").value("Request body is missing or is not valid JSON."))
                .andExpect(jsonPath("$.fieldErrors", hasSize(0)));
    }

    @Test
    void rejectsMissingBody() throws Exception {
        perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON), 400, "VALIDATION_FAILED", "/probe/body")
                .andExpect(jsonPath("$.message").value("Request body is missing or is not valid JSON."));
    }

    @Test
    void returnsNotFoundForUnknownPath() throws Exception {
        perform(get("/api/v1/does-not-exist"), 404, "NOT_FOUND", "/api/v1/does-not-exist")
                .andExpect(jsonPath("$.message").value("No endpoint matches this path."));
    }

    @Test
    void returnsMethodNotAllowedForWrongMethod() throws Exception {
        perform(delete("/probe/body"), 405, "METHOD_NOT_ALLOWED", "/probe/body")
                .andExpect(header().string("Allow", "POST"));
    }

    @Test
    void returnsUnsupportedMediaTypeForNonJsonBody() throws Exception {
        perform(
                post("/probe/body").contentType(MediaType.TEXT_PLAIN).content("name"),
                415,
                "UNSUPPORTED_MEDIA_TYPE",
                "/probe/body");
    }

    @Test
    void mapsBusinessExceptionToItsCodeAndMessage() throws Exception {
        perform(get("/probe/business"), 404, "NOT_FOUND", "/probe/business")
                .andExpect(jsonPath("$.message").value(ErrorProbeController.BUSINESS_MESSAGE));
    }

    @Test
    void hidesDetailsOfUnexpectedException() throws Exception {
        perform(get("/probe/unexpected"), 500, "INTERNAL_ERROR", "/probe/unexpected")
                .andExpect(jsonPath("$.message").value("An unexpected error occurred."))
                .andExpect(content().string(not(containsString(ErrorProbeController.UNEXPECTED_DETAIL))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    void rejectsMissingRequestParameter() throws Exception {
        perform(get("/probe/search"), 400, "VALIDATION_FAILED", "/probe/search")
                .andExpect(jsonPath("$.message").value("Request validation failed."));
    }

    @Test
    void mapsOtherSpringClientErrorToValidationFailedWithoutDetails() throws Exception {
        perform(get("/probe/conflict"), 400, "VALIDATION_FAILED", "/probe/conflict")
                .andExpect(content().string(not(containsString(ErrorProbeController.UNEXPECTED_DETAIL))));
    }

    @Test
    void mapsSpringServerErrorToInternalErrorWithoutDetails() throws Exception {
        perform(get("/probe/unavailable"), 500, "INTERNAL_ERROR", "/probe/unavailable")
                .andExpect(jsonPath("$.message").value("An unexpected error occurred."))
                .andExpect(content().string(not(containsString(ErrorProbeController.UNEXPECTED_DETAIL))));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, int status, String code, String path)
            throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.timestamp").value(NOW))
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.fieldErrors").isArray());
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
