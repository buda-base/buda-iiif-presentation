package io.bdrc.iiif.presentation.resmodels;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import de.digitalcollections.iiif.model.sharedcanvas.Manifest;
import io.bdrc.iiif.presentation.AppConstants;
import io.bdrc.iiif.presentation.ManifestService;
import io.bdrc.iiif.presentation.exceptions.BDRCAPIException;

public class RightsTest {

    static final String PD = "http://creativecommons.org/publicdomain/mark/1.0/";
    static final String INC = "http://rightsstatements.org/vocab/InC/1.0/";

    static ImageInstanceInfo iiInfo(final String mwTriples, final String wTriples) throws BDRCAPIException {
        final String ttl = "@prefix bdo: <http://purl.bdrc.io/ontology/core/> .\n"
                + "@prefix bdr: <http://purl.bdrc.io/resource/> .\n"
                + "@prefix bda: <http://purl.bdrc.io/admindata/> .\n"
                + "@prefix adm: <http://purl.bdrc.io/ontology/admin/> .\n"
                + "bdr:W1 bdo:instanceReproductionOf bdr:MW1 ; bdo:instanceHasVolume bdr:I1 " + wTriples + " .\n"
                + "bdr:I1 bdo:volumeNumber 1 .\n"
                + "bda:W1 adm:adminAbout bdr:W1 ; adm:access bda:AccessOpen ; adm:status bda:StatusReleased ; adm:restrictedInChina false .\n"
                + "bdr:MW1 bdo:instanceHasReproduction bdr:W1 " + mwTriples + " .\n";
        final Model m = ModelFactory.createDefaultModel();
        m.read(new StringReader(ttl), null, "TTL");
        return new ImageInstanceInfo(m, "bdr:W1");
    }

    static String license(final ImageInstanceInfo ii) {
        return LicenseType.fromCopyrightStatus(ii.copyrightStatusUri).getIIIFUri();
    }

    @Test
    public void accessIsRead() throws BDRCAPIException {
        assertEquals(AccessType.OPEN, iiInfo("", "").access);
    }

    @Test
    public void mwStatusIsUsed() throws BDRCAPIException {
        assertEquals(PD, license(iiInfo("; bdo:copyrightStatus bdr:CopyrightPublicDomain", "")));
        assertEquals(INC, license(iiInfo("; bdo:copyrightStatus bdr:CopyrightInCopyright", "")));
    }

    @Test
    public void defaultsToCopyright() throws BDRCAPIException {
        assertEquals(INC, license(iiInfo("", "")));
        assertEquals(INC, license(iiInfo("; bdo:copyrightStatus bdr:CopyrightUndetermined", "")));
    }

    @Test
    public void wOverridesMw() throws BDRCAPIException {
        assertEquals(INC, license(iiInfo("; bdo:copyrightStatus bdr:CopyrightPublicDomain", "; bdo:copyrightStatus bdr:CopyrightInCopyright")));
        assertEquals(PD, license(iiInfo("; bdo:copyrightStatus bdr:CopyrightInCopyright", "; bdo:copyrightStatus bdr:CopyrightPublicDomain")));
    }

    @Test
    public void conflictingValuesMeanCopyright() throws BDRCAPIException {
        assertEquals(INC, license(iiInfo("; bdo:copyrightStatus bdr:CopyrightPublicDomain, bdr:CopyrightInCopyright", "")));
    }

    @Test
    public void scanInfo() throws BDRCAPIException {
        assertNull(iiInfo("", "").scanInfo);
        final List<LangString> si = iiInfo("", "; bdo:scanInfo \"Scanned by X\"@en, \"X-gyis bskrun\"@bo-x-ewts").scanInfo;
        assertEquals(2, si.size());
    }

    @Test
    public void manifestJson() throws Exception {
        final ImageInstanceInfo ii = iiInfo("; bdo:copyrightStatus bdr:CopyrightInCopyright", "; bdo:scanInfo \"Scanned by X\"@en");
        final Manifest manifest = new Manifest("https://iiifpres.bdrc.io/test/manifest");
        ManifestService.addRights(manifest, ii.copyrightStatusUri, ii.scanInfo);
        final ObjectMapper om = AppConstants.IIIFMAPPER;
        final JsonNode json = om.readTree(om.writeValueAsString(manifest));
        assertEquals(INC, json.get("license").asText());
        assertTrue(json.get("metadata").toString().contains("Scanned by X"));
        assertTrue(json.get("metadata").toString().contains("Scan info"));
    }
}
