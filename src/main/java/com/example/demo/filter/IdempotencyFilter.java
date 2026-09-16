package com.example.demo.filter;

import com.example.demo.entity.IdempotencyRecord;
import com.example.demo.repository.IdempotencyRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.util.Optional;

@Component
public class IdempotencyFilter extends OncePerRequestFilter {

    @Autowired
    private IdempotencyRepository repository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = request.getHeader("Idempotency-Key");
        if (key == null || key.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<IdempotencyRecord> recordOpt = repository.findById(key);

        if (recordOpt.isPresent()) {
            IdempotencyRecord record = recordOpt.get();

            if ("IN_PROGRESS".equals(record.getStatus())) {
                response.setStatus(HttpStatus.CONFLICT.value());
                response.setContentType("application/json");
                response.getWriter().write("{\"error\": \"Request in progress. Retry shortly.\"}");
                return;
            } else if ("COMPLETED".equals(record.getStatus())) {
                response.setStatus(record.getResponseStatus());
                response.setContentType("application/json");
                response.getWriter().write(record.getResponseBody());
                return;
            }
        }

        IdempotencyRecord newRecord = new IdempotencyRecord(key, "IN_PROGRESS");
        repository.save(newRecord);

        ContentCachingResponseWrapper responseWrapper = new ContentCachingResponseWrapper(response);

        try {
            filterChain.doFilter(request, responseWrapper);

            String responseBody = new String(responseWrapper.getContentAsByteArray());
            newRecord.setStatus("COMPLETED");
            newRecord.setResponseStatus(responseWrapper.getStatus());
            newRecord.setResponseBody(responseBody);
            repository.save(newRecord);

            responseWrapper.copyBodyToResponse();
        } catch (Exception e) {
            repository.deleteById(key);
            throw e;
        }
    }
}