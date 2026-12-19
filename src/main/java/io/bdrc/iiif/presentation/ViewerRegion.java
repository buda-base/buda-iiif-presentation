package io.bdrc.iiif.presentation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.servlet.http.HttpServletRequest;

import io.bdrc.auth.AuthProps;

/**
 * Resolves whether the viewer of a request is in China.
 *
 * The region set by the CDN in X-BDRC-Viewer-Region is only trusted when the request
 * also carries the shared CDN secret header (cdnSecretHeaderName / cdnSecretHeaderValue).
 * Otherwise the country comes from GeoIP on X-Real-IP. Unknown always means China.
 */
public final class ViewerRegion {

    public static final String REGION_HEADER = "X-BDRC-Viewer-Region";
    public static final String DEFAULT_SECRET_HEADER = "X-Origin-Verify";

    private ViewerRegion() {
    }

    public static boolean isFromTrustedCdn(final HttpServletRequest request) {
        final String expected = AuthProps.getProperty("cdnSecretHeaderValue");
        if (expected == null || expected.isEmpty())
            return false;
        String headerName = AuthProps.getProperty("cdnSecretHeaderName");
        if (headerName == null || headerName.isEmpty())
            headerName = DEFAULT_SECRET_HEADER;
        final String actual = request.getHeader(headerName);
        if (actual == null)
            return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    public static boolean isInChina(final HttpServletRequest request) {
        if (isFromTrustedCdn(request)) {
            // behind the CDN, X-Real-IP is the edge address, so it can't be used as a fallback
            return !"other".equalsIgnoreCase(request.getHeader(REGION_HEADER));
        }
        return GeoLocation.isFromChina(request.getHeader(GeoLocation.HEADER_NAME));
    }
}
