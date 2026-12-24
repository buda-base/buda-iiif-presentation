package io.bdrc.iiif.presentation;

import java.io.IOException;
import java.util.ArrayList;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import io.bdrc.auth.AccessInfo;
import io.bdrc.auth.AccessInfoAuthImpl;
import io.bdrc.auth.AuthProps;
import io.bdrc.auth.TokenValidation;
import io.bdrc.auth.UserProfile;
import io.bdrc.auth.model.Endpoint;
import io.bdrc.auth.rdf.RdfAuthModel;

@Component
@Order(1)
public class IIIFPresAuthFilter implements Filter {

    public final static Logger log = LoggerFactory.getLogger(IIIFPresAuthFilter.class.getName());

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String method = ((HttpServletRequest) request).getMethod();
        try {
            if (!SpringBootIIIFPres.isInChina()) {
                if ("true".equals(AuthProps.getProperty("useAuth")) && !method.equalsIgnoreCase("OPTIONS")) {
                    HttpServletRequest req = (HttpServletRequest) request;
                    boolean isSecuredEndpoint = true;
                    request.setAttribute("access", new AccessInfoAuthImpl());
                    String token = getToken(req.getHeader("Authorization"));
                    TokenValidation validation = null;
                    String path = req.getServletPath();
                    log.debug("PATH in Auth filter is {} for HTTP method: {}", path, method);
                    Endpoint end = null;
                    try {
                        ArrayList<Endpoint> endpoints = RdfAuthModel.getEndpoints();
                        for (Endpoint e : endpoints) {
                            if (path.startsWith(e.getPath())) {
                                end = e;
                                break;
                            }
                        }
                        log.debug("ALL ENDPOINTS >> {}", endpoints);
                        log.debug("for path {} ENDPOINT IN FILTER id {} ", path, end);
                    } catch (Exception e) {
                        e.printStackTrace();
                        end = null;
                    }
                    UserProfile prof = null;
                    if (end == null) {
                        isSecuredEndpoint = false;
                        log.debug("Endpoint with path {} is not secured", path);
                        // endpoint is not secured - Using default (empty
                        // endpoint)
                        // for Access Object end=new Endpoint();
                    } else {
                        isSecuredEndpoint = end.isSecured(method);
                    }
                    if (token != null) {
                        // User is logged on
                        // Getting his profile
                        validation = new TokenValidation(token);
                        prof = validation.getUser();
                        log.debug("token present: true, source: header, valid: {}", validation.isValid());
                        log.debug("profile is {}", prof);
                    }
                    if (isSecuredEndpoint) {
                        // Endpoint is secure
                        if (validation == null) {
                            // no token --> access forbidden
                            ((HttpServletResponse) response).setStatus(403);
                            return;
                        } else {
                        	AccessInfoAuthImpl access = new AccessInfoAuthImpl(prof, end);
                            log.info("FILTER Access matchGroup >> {}", access.matchGroup());
                            log.info("FILTER Access matchRole >> {}", access.matchRole());
                            log.info("FILTER Access matchPerm >> {}", access.matchPermissions());
                            if (!access.hasEndpointAccess()) {
                                ((HttpServletResponse) response).setStatus(403);
                                return;
                            }
                            request.setAttribute("access", access);
                        }
                    } else {
                        // end point not secured
                        if (validation != null) {
                            // token present since validation is not null
                            AccessInfo acc = new AccessInfoAuthImpl(prof, end);
                            request.setAttribute("access", acc);
                            log.debug("Set access to {}", acc);
                        }
                    }
                }
            }
            chain.doFilter(request, response);
        } catch (Exception e) {
            log.error("Auth filter did not go through properly ", e);
            ((HttpServletResponse) response).setStatus(417);
            throw e;
        }
    }

    public static String getToken(final String header) {
        if (header == null) {
            return null;
        }
        if (!header.startsWith("Bearer ")) {
            log.error("Authorization header present but not using the Bearer scheme, scheme: {}", knownScheme(header));
            return null;
        }
        return header.substring(7);
    }

    // only a fixed list of names is logged: the header may be a bare credential
    static String knownScheme(final String header) {
        final int sp = header.indexOf(' ');
        final String scheme = sp < 0 ? "" : header.substring(0, sp);
        for (final String known : new String[] { "Basic", "Bearer", "bearer", "Digest", "XBdrcKey" }) {
            if (known.equals(scheme))
                return known;
        }
        return sp < 0 ? "none" : "other";
    }

}