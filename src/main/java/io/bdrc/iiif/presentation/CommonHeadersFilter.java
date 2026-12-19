package io.bdrc.iiif.presentation;

import java.io.IOException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

/**
 * CORS and caching headers common to all responses. Registered in SpringBootIIIFPres
 * for both REQUEST and ERROR dispatches, before the auth filter.
 *
 * - CORS: "*" without credentials, the only authentication used here is the
 *   Authorization header, which doesn't require credentialed CORS requests
 * - Cache-Control defaults to no-store, endpoints opt in to caching
 * - exactly one Cache-Control header, no Expires
 * - no-store on all errors (status >= 400) and on any response setting a cookie
 */
public class CommonHeadersFilter implements Filter {

    static final int ACCESS_CONTROL_MAX_AGE_IN_SECONDS = 24 * 60 * 60;
    static final String CACHE_CONTROL = "Cache-Control";
    static final String NO_STORE = "no-store";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        final CacheHeaderGuard resp = new CacheHeaderGuard((HttpServletResponse) response);
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Access-Control-Allow-Methods", "PUT, GET, HEAD, OPTIONS");
        resp.setHeader("Access-Control-Allow-Headers",
                "Origin, Accept, X-Requested-With, Content-Type, Access-Control-Request-Method, Access-Control-Request-Headers, Authorization, Keep-Alive, User-Agent, If-Modified-Since, If-None-Match, Cache-Control, Accept-Encoding");
        resp.setHeader("Access-Control-Expose-Headers",
                "Cache-Control, ETag, Last-Modified, Content-Type, Vary, Access-Control-Max-Age, Content-Encoding");
        resp.setHeader("Access-Control-Max-Age", Integer.toString(ACCESS_CONTROL_MAX_AGE_IN_SECONDS));
        resp.setHeader(CACHE_CONTROL, NO_STORE);
        chain.doFilter(request, resp);
    }

    static final class CacheHeaderGuard extends HttpServletResponseWrapper {

        private boolean forceNoStore = false;

        CacheHeaderGuard(final HttpServletResponse response) {
            super(response);
            if (response.getStatus() >= 400)
                forceNoStore();
        }

        private void forceNoStore() {
            this.forceNoStore = true;
            super.setHeader(CACHE_CONTROL, NO_STORE);
        }

        private void setCacheControl(final String value) {
            super.setHeader(CACHE_CONTROL, forceNoStore ? NO_STORE : value);
        }

        private boolean handleSpecialHeader(final String name, final String value) {
            if (CACHE_CONTROL.equalsIgnoreCase(name)) {
                setCacheControl(value);
                return true;
            }
            if ("Expires".equalsIgnoreCase(name) || "Pragma".equalsIgnoreCase(name))
                return true;
            if ("Set-Cookie".equalsIgnoreCase(name))
                forceNoStore();
            return false;
        }

        @Override
        public void setHeader(final String name, final String value) {
            if (!handleSpecialHeader(name, value))
                super.setHeader(name, value);
        }

        @Override
        public void addHeader(final String name, final String value) {
            if (!handleSpecialHeader(name, value))
                super.addHeader(name, value);
        }

        @Override
        public void setDateHeader(final String name, final long date) {
            if (!"Expires".equalsIgnoreCase(name))
                super.setDateHeader(name, date);
        }

        @Override
        public void addDateHeader(final String name, final long date) {
            if (!"Expires".equalsIgnoreCase(name))
                super.addDateHeader(name, date);
        }

        @Override
        public void addCookie(final Cookie cookie) {
            forceNoStore();
            super.addCookie(cookie);
        }

        @Override
        public void setStatus(final int sc) {
            super.setStatus(sc);
            if (sc >= 400)
                forceNoStore();
        }

        @Override
        public void sendError(final int sc) throws IOException {
            if (sc >= 400)
                forceNoStore();
            super.sendError(sc);
        }

        @Override
        public void sendError(final int sc, final String msg) throws IOException {
            if (sc >= 400)
                forceNoStore();
            super.sendError(sc, msg);
        }
    }
}
