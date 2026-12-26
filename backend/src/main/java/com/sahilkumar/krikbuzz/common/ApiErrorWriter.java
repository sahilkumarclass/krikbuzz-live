package com.sahilkumar.krikbuzz.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/** Writes the standard error body from inside the security filter chain, where controller advice cannot reach. */
@Component
@RequiredArgsConstructor
public class ApiErrorWriter {

    private final ObjectMapper mapper;

    public void write(HttpServletRequest req, HttpServletResponse res, HttpStatus status, String code, String message)
            throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        mapper.writeValue(res.getWriter(),
                new ApiError(Instant.now(), status.value(), code, message, req.getRequestURI(), null));
    }
}
