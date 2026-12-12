package com.dreamgames.backendengineeringcasestudy.common;

import java.time.Instant;
import java.util.List;

public record ErrorResponse(String code, String message, Instant timestamp, String path, List<FieldError> fieldErrors) {

    public ErrorResponse {
        fieldErrors = List.copyOf(fieldErrors);
    }

    public record FieldError(String field, String message) {}
}
