package io.bdrc.iiif.presentation;

import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.util.DigestUtils;

import io.bdrc.auth.AuthProps;
import io.bdrc.auth.rdf.RdfConstants;
import io.bdrc.iiif.presentation.resmodels.AccessType;

/**
 * Cache-Control / Vary / ETag for successful responses, see the CDN caching contract.
 * Errors are forced to no-store by CommonHeadersFilter.
 *
 * Properties (all durations in seconds):
 * - max-age: lifetime of shareable responses
 * - max-age-private: lifetime of user-dependent responses
 * - cdnRegionCache: when true, region-dependent responses requested through the CDN are public
 */
public final class HttpCachePolicy {

    public enum Scope {
        /** identical bytes for every user, region and origin */
        PUBLIC,
        /** depends only on China vs not China */
        REGION,
        /** depends on the user */
        PRIVATE
    }

    public static final long DEFAULT_PUBLIC_MAX_AGE_S = 172800;
    public static final long DEFAULT_PRIVATE_MAX_AGE_S = 300;

    private HttpCachePolicy() {
    }

    private static long getSeconds(final String prop, final long defaultValue) {
        final String val = AuthProps.getProperty(prop);
        if (val == null || val.isEmpty())
            return defaultValue;
        return Long.parseLong(val.trim());
    }

    public static long publicMaxAgeSeconds() {
        return getSeconds("max-age", DEFAULT_PUBLIC_MAX_AGE_S);
    }

    public static long privateMaxAgeSeconds() {
        return getSeconds("max-age-private", DEFAULT_PRIVATE_MAX_AGE_S);
    }

    public static boolean regionCacheEnabled() {
        return "true".equals(AuthProps.getProperty("cdnRegionCache"));
    }

    /**
     * The response for a resource is the same for every user only if anonymous users
     * have full access to it, which requires an open access and a released status.
     */
    public static boolean isShareable(final AccessType access, final String statusShortName) {
        return access == AccessType.OPEN && RdfConstants.STATUS_RELEASED.equals(statusShortName);
    }

    public static Scope scopeFor(final AccessType access, final String statusShortName, final Boolean restrictedInChina) {
        if (!isShareable(access, statusShortName))
            return Scope.PRIVATE;
        // null is treated as true, like everywhere else
        if (restrictedInChina == null || restrictedInChina)
            return Scope.REGION;
        return Scope.PUBLIC;
    }

    public static <B extends ResponseEntity.HeadersBuilder<B>> B apply(final B builder, final Scope scope,
            final HttpServletRequest request) {
        switch (scope) {
        case PUBLIC:
            return builder.cacheControl(publicCC());
        case REGION:
            builder.varyBy(ViewerRegion.REGION_HEADER);
            if (regionCacheEnabled() && ViewerRegion.isFromTrustedCdn(request))
                return builder.cacheControl(publicCC());
            return builder.cacheControl(privateCC());
        case PRIVATE:
        default:
            return builder.cacheControl(privateCC()).varyBy(HttpHeaders.AUTHORIZATION);
        }
    }

    public static ResponseEntity<byte[]> ok(final byte[] body, final Scope scope, final HttpServletRequest request) {
        return apply(ResponseEntity.ok(), scope, request).eTag(weakETag(body)).body(body);
    }

    public static CacheControl publicCC() {
        return CacheControl.maxAge(publicMaxAgeSeconds(), TimeUnit.SECONDS).cachePublic();
    }

    public static CacheControl privateCC() {
        return CacheControl.maxAge(privateMaxAgeSeconds(), TimeUnit.SECONDS).cachePrivate();
    }

    // weak so that Tomcat still compresses the response
    public static String weakETag(final byte[] body) {
        return "W/\"" + DigestUtils.md5DigestAsHex(body) + "\"";
    }
}
