package edu.bsu.campus;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestFilter extends OncePerRequestFilter {
  private final ObjectMapper json;

  public RequestFilter(ObjectMapper json) {
    this.json = json;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    String id = UUID.randomUUID().toString();
    req.setAttribute("requestId", id);
    res.setHeader("X-Request-ID", id);
    res.setHeader("Cache-Control", "no-store");
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Referrer-Policy", "no-referrer");
    if (req.getRequestURI().startsWith("/api/v1/"))
      res.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
    if (req.getContentLengthLong() > 65536) {
      SecurityConfig.write(
          json, req, res, 413, "PAYLOAD_TOO_LARGE", "Maximum request body is 64 KiB.");
      return;
    }
    if (Set.of("POST", "PUT", "PATCH").contains(req.getMethod())
        && req.getContentType() != null
        && req.getContentType().startsWith("application/json")) {
      byte[] body = req.getInputStream().readNBytes(65537);
      if (body.length > 65536) {
        SecurityConfig.write(
            json, req, res, 413, "PAYLOAD_TOO_LARGE", "Maximum request body is 64 KiB.");
        return;
      }
      HttpServletRequestWrapper wrapper =
          new HttpServletRequestWrapper(req) {
            @Override
            public ServletInputStream getInputStream() {
              var input = new ByteArrayInputStream(body);
              return new ServletInputStream() {
                public int read() {
                  return input.read();
                }

                public boolean isFinished() {
                  return input.available() == 0;
                }

                public boolean isReady() {
                  return true;
                }

                public void setReadListener(ReadListener listener) {
                  throw new UnsupportedOperationException();
                }
              };
            }

            @Override
            public BufferedReader getReader() {
              return new BufferedReader(
                  new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
            }
          };
      chain.doFilter(wrapper, res);
      return;
    }
    chain.doFilter(req, res);
  }
}
