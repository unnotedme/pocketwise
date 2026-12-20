package com.pocketwise.common.error;

import java.util.List;
import java.util.Map;
import org.springframework.http.ProblemDetail;

public final class ProblemDetails {

    private ProblemDetails() {}

    public static ProblemDetail of(ErrorCode code, String detail, String instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.status().getReasonPhrase());
        problem.setProperty("code", code.name());
        if (instance != null) {
            problem.setInstance(java.net.URI.create(instance));
        }
        return problem;
    }

    public static ProblemDetail withFieldErrors(String detail, String instance, List<Map<String, String>> errors) {
        ProblemDetail problem = of(ErrorCode.VALIDATION_ERROR, detail, instance);
        problem.setProperty("errors", errors);
        return problem;
    }

    /** Hand-rolled JSON for the security filter chain (runs before MVC message converters). */
    public static String json(ErrorCode code, String instance) {
        return "{\"type\":\"about:blank\",\"title\":\"" + code.status().getReasonPhrase()
                + "\",\"status\":" + code.status().value()
                + ",\"code\":\"" + code.name()
                + "\",\"detail\":\"" + code.defaultMessage().replace("\"", "\\\"")
                + "\",\"instance\":\"" + instance.replace("\"", "") + "\"}";
    }
}
