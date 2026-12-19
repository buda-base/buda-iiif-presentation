package io.bdrc.iiif.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.bdrc.auth.AccessInfo;
import io.bdrc.auth.AuthProps;
import io.bdrc.iiif.presentation.exceptions.BDRCAPIException;
import io.bdrc.iiif.presentation.exceptions.IIIFAPIExceptionHandler;
import io.bdrc.iiif.presentation.resmodels.AccessType;
import io.bdrc.iiif.presentation.resmodels.ImageGroupInfo;
import io.bdrc.iiif.presentation.resmodels.ImageInfoList;
import io.bdrc.iiif.presentation.resmodels.ImageInstanceInfo;
import io.bdrc.iiif.presentation.resmodels.InstanceInfo;
import io.bdrc.iiif.presentation.resservices.ImageInfoListService;
import io.bdrc.iiif.presentation.resservices.ServiceCache;

/**
 * Cache-Control / Vary / CORS headers for representative branches, see
 * HttpCachePolicy and CommonHeadersFilter.
 */
public class CacheHeadersTest {

    static final String SECRET_HEADER = "X-Origin-Verify";
    static final String SECRET = "test-cdn-secret";
    static final String RELEASED = "http://purl.bdrc.io/admindata/StatusReleased";
    static final String WITHDRAWN = "http://purl.bdrc.io/admindata/StatusWithdrawn";
    static final int NB_IMAGES = 60;

    static final String PUBLIC_CC = "max-age=172800, public";
    static final String PRIVATE_CC = "max-age=300, private";
    static final String NO_STORE = "no-store";

    static Properties props;
    MockMvc mvc;

    static class StubAccess implements AccessInfo {
        final AccessLevel level;
        final boolean logged;

        StubAccess(final AccessLevel level, final boolean logged) {
            this.level = level;
            this.logged = logged;
        }

        @Override
        public AccessLevel hasResourcePDFAccess(String a, String s, String r, String ip, List<String> c) {
            return level;
        }

        @Override
        public AccessLevel hasResourceAccess(String a, String s, String r) {
            return level;
        }

        @Override
        public boolean isLogged() {
            return logged;
        }

        @Override
        public boolean isAdmin() {
            return false;
        }

        @Override
        public boolean isEditor() {
            return false;
        }

        @Override
        public boolean isContributor() {
            return false;
        }

        @Override
        public String getId() {
            return logged ? "U1" : null;
        }

        @Override
        public boolean hasEndpointAccess() {
            return true;
        }
    }

    @RestController
    public static class ErrorsController {
        @GetMapping("/test/429")
        public String tooMany() throws BDRCAPIException {
            throw new BDRCAPIException(429, AppConstants.GENERIC_APP_ERROR_CODE, "slow down");
        }

        @GetMapping("/test/cookie")
        public ResponseEntity<String> cookie(HttpServletResponse resp) {
            resp.addCookie(new Cookie("c", "v"));
            return ResponseEntity.ok().cacheControl(HttpCachePolicy.publicCC()).body("ok");
        }

        @GetMapping("/test/rawstatus")
        public void rawStatus(HttpServletResponse resp) {
            // what IIIFPresAuthFilter does
            resp.setStatus(403);
        }

        @GetMapping("/test/expires")
        public ResponseEntity<String> expires(HttpServletResponse resp) {
            resp.addHeader("Cache-Control", CacheControl.noCache().getHeaderValue());
            resp.setDateHeader("Expires", 0);
            resp.addHeader("Expires", "0");
            return ResponseEntity.ok().cacheControl(HttpCachePolicy.publicCC()).body("ok");
        }

        @GetMapping("/test/plain")
        public String plain() {
            return "ok";
        }
    }

    @BeforeAll
    public static void init() {
        props = new Properties();
        props.setProperty("authEnabled", "false");
        props.setProperty("iiifprefix", "https://iiifpres.bdrc.io/");
        props.setProperty("imageserver", "https://iiif.bdrc.io/");
        props.setProperty("dataserver", "http://purl.bdrc.io/");
        props.setProperty("geolite_countryDB", "/nonexistent/GeoLite2-Country.mmdb");
        props.setProperty("bvmgitpath", "/nonexistent/");
        props.setProperty("max-age", "172800");
        props.setProperty("max-age-private", "300");
        props.setProperty("cdnSecretHeaderName", SECRET_HEADER);
        props.setProperty("cdnSecretHeaderValue", SECRET);
        AuthProps.init(props);
        ServiceCache.init();
        addVolume("I1OPEN", AccessType.OPEN, RELEASED, false, null);
        addVolume("I1OPENCN", AccessType.OPEN, RELEASED, true, null);
        addVolume("I1OPENWD", AccessType.OPEN, WITHDRAWN, false, null);
        addVolume("I1FU", AccessType.FAIR_USE, RELEASED, false, null);
        addVolume("I1RESTR", AccessType.RESTR_BDRC, RELEASED, false, null);
        addVolume("I1EXT", AccessType.OPEN, RELEASED, false, "https://example.org/manifest.json");
        addInstance("MW1OPEN", "W1OPEN", AccessType.OPEN, false);
        addInstance("MW1RESTR", "W1RESTR", AccessType.RESTR_BDRC, false);
    }

    @BeforeEach
    public void setup() {
        props.setProperty("cdnRegionCache", "true");
        mvc = MockMvcBuilders.standaloneSetup(new IIIFPresentationService(), new ErrorsController())
                .setControllerAdvice(new IIIFAPIExceptionHandler()).addFilters(new CommonHeadersFilter()).build();
    }

    static void addVolume(final String lname, final AccessType access, final String status, final boolean ric,
            final String externalManifest) {
        final ImageGroupInfo vi = new ImageGroupInfo();
        vi.access = access;
        vi.statusUri = status;
        vi.restrictedInChina = ric;
        vi.imageGroupLname = lname;
        vi.imageInstanceUri = AppConstants.BDR + "W" + lname;
        vi.volumeNumber = 1;
        vi.pagesIntroTbrc = 0;
        if (externalManifest != null)
            vi.iiifManifestUri = java.net.URI.create(externalManifest);
        ServiceCache.put(Optional.of(vi), AppConstants.CACHEPREFIX_VI + "bdr:" + lname);
        final List<ImageInfoList.ImageInfo> images = new ArrayList<>();
        for (int i = 1; i <= NB_IMAGES; i++)
            images.add(new ImageInfoList.ImageInfo(1000, 1500, String.format("%s%04d.jpg", lname, i), null));
        ServiceCache.put(Optional.of(new ImageInfoList(images)),
                AppConstants.CACHEPREFIX_IIL + ImageInfoListService.getKey("W" + lname, lname));
        ServiceCache.put(Optional.empty(), AppConstants.CACHEPREFIX_BVM + lname);
    }

    static void addInstance(final String instanceLname, final String iinstanceLname, final AccessType access,
            final boolean ric) {
        final InstanceInfo inf = new InstanceInfo();
        inf.rootAccess = access;
        inf.rootStatusUri = RELEASED;
        inf.rootRestrictedInChina = ric;
        inf.isRoot = true;
        inf.imageInstanceQname = "bdr:" + iinstanceLname;
        ServiceCache.put(Optional.of(inf), AppConstants.CACHEPREFIX_WI + "bdr:" + instanceLname);
        final ImageInstanceInfo iinf = new ImageInstanceInfo();
        iinf.access = access;
        iinf.statusUri = RELEASED;
        iinf.restrictedInChina = ric;
        iinf.instanceUri = AppConstants.BDR + instanceLname;
        iinf.volumes = Collections.singletonList(
                new ImageInstanceInfo.VolumeInfoSmall(AppConstants.BDR + "I" + iinstanceLname, 1, null));
        ServiceCache.put(Optional.of(iinf), AppConstants.CACHEPREFIX_II + "bdr:" + iinstanceLname);
    }

    MockHttpServletResponse perform(final MockHttpServletRequestBuilder req) throws Exception {
        final MockHttpServletResponse resp = mvc.perform(req).andReturn().getResponse();
        assertContractInvariants(resp);
        return resp;
    }

    static MockHttpServletRequestBuilder viaCdn(final MockHttpServletRequestBuilder req, final String region) {
        req.header(SECRET_HEADER, SECRET);
        if (region != null)
            req.header(ViewerRegion.REGION_HEADER, region);
        return req;
    }

    static String canvasUrl(final String lname, final int n) {
        return String.format("/v:bdr:%s/canvas/%s%04d.jpg", lname, lname, n);
    }

    // rules that apply to every response
    static void assertContractInvariants(final MockHttpServletResponse resp) {
        assertEquals(1, resp.getHeaders("Cache-Control").size(), "exactly one Cache-Control");
        assertNull(resp.getHeader("Expires"));
        assertEquals("*", resp.getHeader("Access-Control-Allow-Origin"));
        assertNull(resp.getHeader("Access-Control-Allow-Credentials"), "no credentials with *");
        if (resp.getStatus() >= 400)
            assertEquals(NO_STORE, resp.getHeader("Cache-Control"));
    }

    static boolean varies(final MockHttpServletResponse resp, final String header) {
        for (final String v : resp.getHeaders("Vary"))
            for (final String part : v.split(","))
                if (part.trim().equalsIgnoreCase(header))
                    return true;
        return false;
    }

    static void assertPublic(final MockHttpServletResponse resp) {
        assertEquals(200, resp.getStatus());
        assertEquals(PUBLIC_CC, resp.getHeader("Cache-Control"));
        assertFalse(varies(resp, "Authorization"));
        assertJson(resp);
        assertNotNull(resp.getHeader("ETag"));
        assertTrue(resp.getHeader("ETag").startsWith("W/\""));
    }

    static void assertPrivate(final MockHttpServletResponse resp) {
        assertEquals(200, resp.getStatus());
        assertEquals(PRIVATE_CC, resp.getHeader("Cache-Control"));
        assertTrue(varies(resp, "Authorization"));
        assertJson(resp);
        assertNotNull(resp.getHeader("ETag"));
    }

    // for branches where a denial may or may not be enabled: either way the headers must be safe
    static void assertPrivateOrDenied(final MockHttpServletResponse resp, final int deniedStatus) {
        if (resp.getStatus() == 200)
            assertPrivate(resp);
        else
            assertNoStore(resp, deniedStatus);
    }

    static void assertJson(final MockHttpServletResponse resp) {
        assertTrue(resp.getContentType().startsWith("application/json"), resp.getContentType());
    }

    static void assertNoStore(final MockHttpServletResponse resp, final int status) {
        assertEquals(status, resp.getStatus());
        assertEquals(NO_STORE, resp.getHeader("Cache-Control"));
    }

    // open

    @Test
    public void openManifestAnonymous() throws Exception {
        final MockHttpServletResponse resp = perform(get("/v:bdr:I1OPEN/manifest"));
        assertPublic(resp);
        assertFalse(varies(resp, ViewerRegion.REGION_HEADER));
    }

    @Test
    public void openManifestWithOrigin() throws Exception {
        final MockHttpServletResponse resp = perform(get("/2.1.1/v:bdr:I1OPEN/manifest").header("Origin", "https://library.bdrc.io"));
        assertPublic(resp);
    }

    @Test
    public void openManifestSameBytesForLoggedUser() throws Exception {
        final MockHttpServletResponse anon = perform(get("/v:bdr:I1OPEN/manifest"));
        final MockHttpServletResponse logged = perform(get("/v:bdr:I1OPEN/manifest")
                .requestAttr("access", new StubAccess(AccessInfo.AccessLevel.OPEN, true)));
        assertPublic(logged);
        assertEquals(anon.getContentAsString(), logged.getContentAsString());
        assertEquals(anon.getHeader("ETag"), logged.getHeader("ETag"));
    }

    @Test
    public void openManifestNotModified() throws Exception {
        final String etag = perform(get("/v:bdr:I1OPEN/manifest")).getHeader("ETag");
        final MockHttpServletResponse resp = perform(get("/v:bdr:I1OPEN/manifest").header("If-None-Match", etag));
        assertEquals(304, resp.getStatus());
        assertEquals(PUBLIC_CC, resp.getHeader("Cache-Control"));
        assertEquals(etag, resp.getHeader("ETag"));
    }

    @Test
    public void openCanvas() throws Exception {
        assertPublic(perform(get(canvasUrl("I1OPEN", 30))));
    }

    @Test
    public void openImageList() throws Exception {
        final MockHttpServletResponse resp = perform(get("/il/v:bdr:I1OPEN"));
        assertPublic(resp);
        assertTrue(resp.getContentAsString().startsWith("[{\"width\":1000,\"height\":1500,\"filename\":\"I1OPEN0001.jpg\"}"));
    }

    @Test
    public void openCollectionUsesSeconds() throws Exception {
        assertPublic(perform(get("/collection/wio:bdr:MW1OPEN")));
    }

    @Test
    public void openButNotReleasedIsPrivate() throws Exception {
        // admins and anonymous users don't get the same result
        assertPrivate(perform(get("/v:bdr:I1OPENWD/manifest")
                .requestAttr("access", new StubAccess(AccessInfo.AccessLevel.OPEN, true))));
        assertNoStore(perform(get(canvasUrl("I1OPENWD", 30))
                .requestAttr("access", new StubAccess(AccessInfo.AccessLevel.NOACCESS, false))), 401);
    }

    @Test
    public void externalManifestRedirect() throws Exception {
        final MockHttpServletResponse resp = perform(get("/v:bdr:I1EXT/manifest"));
        assertEquals(302, resp.getStatus());
        assertEquals("https://example.org/manifest.json", resp.getHeader("Location"));
        assertEquals(PUBLIC_CC, resp.getHeader("Cache-Control"));
    }

    // restricted in China (open access)

    @Test
    public void restrictedInChinaCanvasCdnOther() throws Exception {
        final MockHttpServletResponse resp = perform(viaCdn(get(canvasUrl("I1OPENCN", 30)), "other"));
        assertEquals(200, resp.getStatus());
        assertEquals(PUBLIC_CC, resp.getHeader("Cache-Control"));
        assertTrue(varies(resp, ViewerRegion.REGION_HEADER));
    }

    @Test
    public void restrictedInChinaCanvasCdnCn() throws Exception {
        final MockHttpServletResponse resp = perform(viaCdn(get(canvasUrl("I1OPENCN", 30)), "cn"));
        assertNoStore(resp, 403);
    }

    @Test
    public void restrictedInChinaCanvasCdnNoRegion() throws Exception {
        assertNoStore(perform(viaCdn(get(canvasUrl("I1OPENCN", 30)), null)), 403);
        assertNoStore(perform(viaCdn(get(canvasUrl("I1OPENCN", 30)), "garbage")), 403);
    }

    @Test
    public void regionHeaderIgnoredWithoutSecret() throws Exception {
        // no GeoIP database in tests: unknown country means China
        assertNoStore(perform(get(canvasUrl("I1OPENCN", 30)).header(ViewerRegion.REGION_HEADER, "other")), 403);
        assertNoStore(perform(get(canvasUrl("I1OPENCN", 30)).header(ViewerRegion.REGION_HEADER, "other")
                .header(SECRET_HEADER, "wrong")), 403);
    }

    @Test
    public void restrictedInChinaFallbackToPrivate() throws Exception {
        props.setProperty("cdnRegionCache", "false");
        final MockHttpServletResponse resp = perform(viaCdn(get(canvasUrl("I1OPENCN", 30)), "other"));
        assertEquals(200, resp.getStatus());
        assertEquals(PRIVATE_CC, resp.getHeader("Cache-Control"));
        assertTrue(varies(resp, ViewerRegion.REGION_HEADER));
    }

    @Test
    public void restrictedInChinaManifestIsRegionScoped() throws Exception {
        final MockHttpServletResponse other = perform(viaCdn(get("/v:bdr:I1OPENCN/manifest"), "other"));
        assertEquals(PUBLIC_CC, other.getHeader("Cache-Control"));
        assertTrue(varies(other, ViewerRegion.REGION_HEADER));
        // not through the CDN (no GeoIP in tests, so China): never public
        final MockHttpServletResponse direct = perform(get("/v:bdr:I1OPENCN/manifest"));
        if (direct.getStatus() == 200) {
            assertEquals(PRIVATE_CC, direct.getHeader("Cache-Control"));
            assertTrue(varies(direct, ViewerRegion.REGION_HEADER));
        } else {
            assertNoStore(direct, 403);
        }
    }

    @Test
    public void viewerRegionResolution() {
        final org.springframework.mock.web.MockHttpServletRequest req = new org.springframework.mock.web.MockHttpServletRequest();
        assertTrue(ViewerRegion.isInChina(req));
        req.addHeader(ViewerRegion.REGION_HEADER, "other");
        assertTrue(ViewerRegion.isInChina(req));
        req.addHeader(SECRET_HEADER, SECRET);
        assertTrue(ViewerRegion.isFromTrustedCdn(req));
        assertFalse(ViewerRegion.isInChina(req));
        props.setProperty("cdnSecretHeaderValue", "");
        try {
            assertFalse(ViewerRegion.isFromTrustedCdn(req));
            assertTrue(ViewerRegion.isInChina(req));
        } finally {
            props.setProperty("cdnSecretHeaderValue", SECRET);
        }
    }

    // fair use

    @Test
    public void fairUseManifestAnonymous() throws Exception {
        final MockHttpServletResponse resp = perform(viaCdn(get("/v:bdr:I1FU/manifest"), "other")
                .requestAttr("access", new StubAccess(AccessInfo.AccessLevel.FAIR_USE, false)));
        assertPrivate(resp);
        assertTrue(resp.getContentAsString().contains("static::error-copyright"));
    }

    @Test
    public void fairUseManifestInChina() throws Exception {
        assertPrivateOrDenied(perform(viaCdn(get("/v:bdr:I1FU/manifest"), "cn")
                .requestAttr("access", new StubAccess(AccessInfo.AccessLevel.FAIR_USE, false))), 401);
    }

    @Test
    public void fairUseCanvas() throws Exception {
        final StubAccess anon = new StubAccess(AccessInfo.AccessLevel.FAIR_USE, false);
        assertPrivate(perform(viaCdn(get(canvasUrl("I1FU", 5)), "other").requestAttr("access", anon)));
        assertNoStore(perform(viaCdn(get(canvasUrl("I1FU", 30)), "other").requestAttr("access", anon)), 401);
        assertNoStore(perform(viaCdn(get(canvasUrl("I1FU", 30)), "other")
                .requestAttr("access", new StubAccess(AccessInfo.AccessLevel.FAIR_USE, true))), 403);
        // FAIR_USE becomes NOACCESS in China
        assertNoStore(perform(viaCdn(get(canvasUrl("I1FU", 5)), "cn").requestAttr("access", anon)), 401);
    }

    // restricted

    @Test
    public void restrictedLoggedInWithAccess() throws Exception {
        final StubAccess acc = new StubAccess(AccessInfo.AccessLevel.OPEN, true);
        assertPrivate(perform(get("/v:bdr:I1RESTR/manifest").requestAttr("access", acc)));
        assertPrivate(perform(get(canvasUrl("I1RESTR", 30)).requestAttr("access", acc)));
        assertPrivate(perform(get("/collection/wio:bdr:MW1RESTR").requestAttr("access", acc)));
    }

    @Test
    public void restrictedLoggedInWithoutAccess() throws Exception {
        final StubAccess acc = new StubAccess(AccessInfo.AccessLevel.NOACCESS, true);
        assertNoStore(perform(get(canvasUrl("I1RESTR", 30)).requestAttr("access", acc)), 403);
        assertPrivateOrDenied(perform(get("/v:bdr:I1RESTR/manifest").requestAttr("access", acc)), 403);
    }

    @Test
    public void restrictedAnonymous() throws Exception {
        final StubAccess acc = new StubAccess(AccessInfo.AccessLevel.NOACCESS, false);
        assertNoStore(perform(get(canvasUrl("I1RESTR", 30)).requestAttr("access", acc)), 401);
        assertPrivateOrDenied(perform(get("/v:bdr:I1RESTR/manifest").requestAttr("access", acc)), 401);
        assertPrivateOrDenied(perform(get("/collection/wio:bdr:MW1RESTR").requestAttr("access", acc)), 401);
    }

    // errors

    @Test
    public void notFound() throws Exception {
        assertNoStore(perform(get("/collection/foo")), 404);
        assertNoStore(perform(get("/v:bdr:I1OPEN::100-200/manifest")), 404);
        assertNoStore(perform(get("/v:bdr:I1EXT/canvas/x.jpg")), 404);
    }

    @Test
    public void tooManyRequests() throws Exception {
        assertNoStore(perform(get("/test/429")), 429);
    }

    @Test
    public void rawStatusFromFilter() throws Exception {
        assertNoStore(perform(get("/test/rawstatus")), 403);
    }

    @Test
    public void setCookieIsNoStore() throws Exception {
        final MockHttpServletResponse resp = perform(get("/test/cookie"));
        assertEquals(200, resp.getStatus());
        assertEquals(NO_STORE, resp.getHeader("Cache-Control"));
    }

    @Test
    public void singleCacheControlNoExpires() throws Exception {
        final MockHttpServletResponse resp = perform(get("/test/expires"));
        assertEquals(PUBLIC_CC, resp.getHeader("Cache-Control"));
    }

    @Test
    public void defaultIsNoStore() throws Exception {
        assertEquals(NO_STORE, perform(get("/test/plain")).getHeader("Cache-Control"));
    }
}
