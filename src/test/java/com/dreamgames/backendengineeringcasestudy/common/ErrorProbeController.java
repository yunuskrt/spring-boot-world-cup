package com.dreamgames.backendengineeringcasestudy.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/probe")
class ErrorProbeController {

    static final String UNEXPECTED_DETAIL = "secret internal detail";
    static final String BUSINESS_MESSAGE = "The probe resource does not exist.";

    record ProbeRequest(@NotBlank String name) {}

    static class ProbeNotFoundException extends BusinessException {
        ProbeNotFoundException() {
            super(ErrorCode.NOT_FOUND, BUSINESS_MESSAGE);
        }
    }

    @PostMapping("/body")
    void acceptBody(@Valid @RequestBody ProbeRequest request) {}

    @GetMapping("/items/{id}")
    void getItem(@PathVariable @Positive long id) {}

    @PostMapping("/items/{id}")
    void updateItem(@PathVariable @Positive long id, @Valid @RequestBody ProbeRequest request) {}

    @GetMapping("/business")
    void failWithBusinessException() {
        throw new ProbeNotFoundException();
    }

    @GetMapping("/unexpected")
    void failUnexpectedly() {
        throw new IllegalStateException(UNEXPECTED_DETAIL);
    }

    @GetMapping("/search")
    void search(@RequestParam String query) {}

    @GetMapping("/conflict")
    void failWithSpringConflict() {
        throw new ResponseStatusException(HttpStatus.CONFLICT, UNEXPECTED_DETAIL);
    }

    @GetMapping("/unavailable")
    void failWithSpringServerError() {
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, UNEXPECTED_DETAIL);
    }
}
