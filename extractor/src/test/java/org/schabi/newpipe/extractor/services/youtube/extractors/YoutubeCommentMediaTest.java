package org.schabi.newpipe.extractor.services.youtube.extractors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.extractor.comments.CommentsInfoItemsCollector;
import org.schabi.newpipe.extractor.localization.Localization;

import java.util.Map;

class YoutubeCommentMediaTest {
    private static final String SOURCES = "{\"sources\":[{\"url\":\"https://example.org/a.webp\","
            + "\"width\":240,\"height\":120}]}";

    private CommentsInfoItem extract(final String content, final boolean attachment) throws Exception {
        final JsonObject model = JsonParser.object().from("{\"commentKey\":\"c\","
                + "\"toolbarStateKey\":\"t\",\"commentSurfaceKey\":\"s\",\"commentId\":\"example\"}");
        final JsonObject comment = JsonParser.object().from("{\"commentEntityPayload\":{"
                + "\"author\":{\"displayName\":\"Example\",\"channelId\":\"channel\"},"
                + "\"properties\":{\"content\":" + content + "}}}");
        final JsonObject surface = JsonParser.object().from("{\"commentSurfaceEntityPayload\":{"
                + "\"imageAttachmentViewModel\":{\"commentImageAttachmentViewModel\":{"
                + "\"image\":" + SOURCES + "}}}}");
        final Map<String, JsonObject> payloads = attachment
                ? Map.of("c", comment, "t", new JsonObject(), "s", surface)
                : Map.of("c", comment, "t", new JsonObject());
        return new CommentsInfoItemsCollector(0).extract(new YoutubeCommentsEUVMInfoItemExtractor(
                model, null, payloads, "https://example.org/",
                ServiceList.YouTube.getTimeAgoParser(Localization.DEFAULT)));
    }

    @Test
    void animatedImageWithoutText() throws Exception {
        final CommentsInfoItem item = extract("{\"content\":\"\"}", true);
        assertEquals("", item.getCommentText().getContent());
        assertEquals(240, item.getCommentImages().get(0).getWidth());
        assertTrue(item.getCommentEmojis().isEmpty());
    }

    @Test
    void keepsInlineEmojiSeparateFromHtmlAndAttachment() throws Exception {
        final CommentsInfoItem item = extract("{\"content\":\"🌲 & :smile:\",\"attachmentRuns\":["
                + "{\"startIndex\":5,\"length\":7,\"element\":{\"type\":{\"imageType\":{\"image\":"
                + SOURCES + "}}}},{\"startIndex\":1,\"length\":2147483647}]}", true);
        assertEquals("🌲 &amp; :smile:", item.getCommentText().getContent());
        assertEquals("https://example.org/a.webp", item.getCommentEmojis().get(":smile:").get(0).getUrl());
        assertEquals(1, item.getCommentImages().size());
    }

    @Test
    void missingSurfaceAndLiteralShortcodeArePlainText() throws Exception {
        final CommentsInfoItem item = extract("{\"content\":\":example:\"}", false);
        assertTrue(item.getCommentEmojis().isEmpty());
        assertTrue(item.getCommentImages().isEmpty());
        assertEquals(":example:", item.getCommentText().getContent());
    }
}
