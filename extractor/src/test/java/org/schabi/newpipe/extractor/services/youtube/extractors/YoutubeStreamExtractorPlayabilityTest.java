package org.schabi.newpipe.extractor.services.youtube.extractors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;

import org.junit.jupiter.api.Test;

import java.util.List;

class YoutubeStreamExtractorPlayabilityTest {
    @Test
    void formatMetadataWithoutPlaybackUrlsDoesNotStopFallback() throws Exception {
        final JsonObject data = JsonParser.object().from("{"
                + "\"serverAbrStreamingUrl\":\"https://example.org/abr\","
                + "\"adaptiveFormats\":[{\"itag\":140},{\"itag\":137,\"url\":\"\"}]}");

        assertFalse(YoutubeStreamExtractor.hasPlayableFormats(data));
        assertTrue(YoutubeStreamExtractor.hasOnlyFormatMetadata(data));
        assertFalse(YoutubeStreamExtractor.hasOnlyFormatMetadata(null));
        assertFalse(YoutubeStreamExtractor.hasOnlyFormatMetadata(new JsonObject()));
        assertFalse(YoutubeStreamExtractor.hasPlayableFormats(null));
        assertFalse(YoutubeStreamExtractor.hasPlayableFormats(new JsonObject()));
    }

    @Test
    void directAndCipheredFormatsStopFallback() throws Exception {
        for (final String key : List.of("formats", "adaptiveFormats")) {
            for (final String field : List.of("url", "signatureCipher", "cipher")) {
                final JsonObject data = JsonParser.object().from("{\"" + key
                        + "\":[{\"itag\":139},{\"itag\":140,\"" + field + "\":\"link\"}]}");

                assertTrue(YoutubeStreamExtractor.hasPlayableFormats(data), key + " " + field);
                assertFalse(YoutubeStreamExtractor.hasOnlyFormatMetadata(data));
            }
        }
    }

    @Test
    void detectsCountryRestrictionInTopLevelReason() throws Exception {
        final JsonObject response = JsonParser.object().from("{"
                + "\"playabilityStatus\":{"
                + "\"status\":\"UNPLAYABLE\","
                + "\"reason\":\"The uploader has not made this video available "
                + "in your country\"}}"
        );

        assertTrue(YoutubeStreamExtractor.isGeographicallyRestrictedPlayerResponse(response));
    }

    @Test
    void detectsCountryRestrictionInDetailedReason() throws Exception {
        final JsonObject response = JsonParser.object().from("{"
                + "\"playabilityStatus\":{"
                + "\"status\":\"ERROR\","
                + "\"reason\":\"Video unavailable\","
                + "\"errorScreen\":{\"playerErrorMessageRenderer\":{"
                + "\"subreason\":{\"simpleText\":\"Not available in this country\"}}}}}"
        );

        assertTrue(YoutubeStreamExtractor.isGeographicallyRestrictedPlayerResponse(response));
    }

    @Test
    void doesNotMisclassifyGenericUnavailability() throws Exception {
        final JsonObject response = JsonParser.object().from("{"
                + "\"playabilityStatus\":{"
                + "\"status\":\"UNPLAYABLE\","
                + "\"reason\":\"Video unavailable\"}}"
        );

        assertFalse(YoutubeStreamExtractor.isGeographicallyRestrictedPlayerResponse(response));
    }

    @Test
    void extractsAvailableCountryCodesFromMicroformat() throws Exception {
        final JsonObject response = JsonParser.object().from("{"
                + "\"microformat\":{\"playerMicroformatRenderer\":{"
                + "\"availableCountries\":[\"NL\",\"BE\",\"GB\",\"NL\"]}}}"
        );

        assertEquals(List.of("NL", "BE", "GB"),
                YoutubeStreamExtractor.getAvailableCountries(response));
    }
}
