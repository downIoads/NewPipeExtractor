/*
 * Created by Christian Schabesberger on 06.08.15.
 *
 * Copyright (C) 2019 Christian Schabesberger <chris.schabesberger@mailbox.org>
 * YoutubeStreamExtractor.java is part of NewPipe Extractor.
 *
 * NewPipe Extractor is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * NewPipe Extractor is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with NewPipe Extractor. If not, see <https://www.gnu.org/licenses/>.
 */

package org.schabi.newpipe.extractor.services.youtube.extractors;

import static org.schabi.newpipe.extractor.services.youtube.ItagItem.APPROX_DURATION_MS_UNKNOWN;
import static org.schabi.newpipe.extractor.services.youtube.ItagItem.CONTENT_LENGTH_UNKNOWN;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeDescriptionHelper.attributedDescriptionToHtml;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.CONTENT_CHECK_OK;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.CPN;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.RACY_CHECK_OK;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.VIDEO_ID;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.fixThumbnailUrl;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.generateContentPlaybackNonce;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getImagesFromThumbnailsArray;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getJsonPostResponse;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getTextFromObject;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.prepareDesktopJsonBuilder;
import static org.schabi.newpipe.extractor.utils.Utils.isNullOrEmpty;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonWriter;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.InfoItemExtractor;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.MetaInfo;
import org.schabi.newpipe.extractor.MultiInfoItemsCollector;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ContentNotYetAvailableException;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;
import org.schabi.newpipe.extractor.exceptions.PaidContentException;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.exceptions.PrivateContentException;
import org.schabi.newpipe.extractor.exceptions.YoutubeMissingStreamUrlsException;
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException;
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException;
import org.schabi.newpipe.extractor.linkhandler.LinkHandler;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.DateWrapper;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.localization.TimeAgoParser;
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager;
import org.schabi.newpipe.extractor.services.youtube.ItagItem;
import org.schabi.newpipe.extractor.services.youtube.PoTokenProvider;
import org.schabi.newpipe.extractor.services.youtube.PoTokenResult;
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager;
import org.schabi.newpipe.extractor.services.youtube.YoutubeMetaInfoHelper;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.services.youtube.YoutubeStreamHelper;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeChannelLinkHandlerFactory;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.Frameset;
import org.schabi.newpipe.extractor.stream.Stream;
import org.schabi.newpipe.extractor.stream.StreamExtractor;
import org.schabi.newpipe.extractor.stream.StreamSegment;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.SubtitlesStream;
import org.schabi.newpipe.extractor.stream.VideoStream;
import org.schabi.newpipe.extractor.utils.JsonUtils;
import org.schabi.newpipe.extractor.utils.LocaleCompat;
import org.schabi.newpipe.extractor.utils.Pair;
import org.schabi.newpipe.extractor.utils.Parser;
import org.schabi.newpipe.extractor.utils.Utils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.stream.Collectors;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public class YoutubeStreamExtractor extends StreamExtractor {
    private static final String PREMIERED = "Premiered ";
    private static final String PREMIERED_ON = "Premiered on ";

    @Nullable
    private static PoTokenProvider poTokenProvider;
    private static boolean fetchIosClient;

    private JsonObject playerResponse;
    private JsonObject nextResponse;

    @Nullable
    private JsonObject iosStreamingData;
    @Nullable
    private JsonObject androidStreamingData;
    @Nullable
    private JsonObject androidVrStreamingData;
    @Nullable
    private JsonObject visionOsStreamingData;
    @Nullable
    private JsonObject html5StreamingData;
    @Nullable
    private JsonObject androidPlayerResponse;
    @Nullable
    private JsonObject androidVrPlayerResponse;
    @Nullable
    private JsonObject visionOsPlayerResponse;
    @Nullable
    private JsonObject iosPlayerResponse;

    private JsonObject videoPrimaryInfoRenderer;
    private JsonObject videoSecondaryInfoRenderer;
    private JsonObject playerMicroFormatRenderer;
    private JsonObject playerCaptionsTracklistRenderer;
    private int ageLimit = -1;
    private StreamType streamType;
    private long ytTraceStartNanos;

    // We need to store the contentPlaybackNonces because we need to append them to videoplayback
    // URLs (with the cpn parameter).
    // Also because a nonce should be unique, it should be different between clients used, so
    // three different strings are used.
    private String iosCpn;
    private String androidCpn;
    private String androidVrCpn;
    private String visionOsCpn;
    private String html5Cpn;

    @Nullable
    private String html5StreamingUrlsPoToken;
    @Nullable
    private String androidStreamingUrlsPoToken;
    @Nullable
    private String iosStreamingUrlsPoToken;

    public YoutubeStreamExtractor(final StreamingService service, final LinkHandler linkHandler) {
        super(service, linkHandler);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Impl
    //////////////////////////////////////////////////////////////////////////*/

    @Nonnull
    @Override
    public String getName() throws ParsingException {
        assertPageFetched();
        String title;

        // Try to get the video's original title, which is untranslated
        title = playerResponse.getObject("videoDetails").getString("title");

        if (isNullOrEmpty(title)) {
            title = getTextFromObject(getVideoPrimaryInfoRenderer().getObject("title"));

            if (isNullOrEmpty(title)) {
                throw new ParsingException("Could not get name");
            }
        }

        return title;
    }

    @Nullable
    @Override
    public String getTextualUploadDate() {
        String timestamp = playerMicroFormatRenderer.getString("uploadDate", "");
        if (timestamp.isEmpty()) {
            timestamp = playerMicroFormatRenderer.getString("publishDate", "");
        }
        if (!timestamp.isEmpty()) {
            return timestamp;
        }

        final var liveDetails = playerMicroFormatRenderer.getObject("liveBroadcastDetails");
        timestamp = liveDetails.getString("endTimestamp", ""); // an ended live stream
        if (timestamp.isEmpty()) {
            // a running live stream
            timestamp = liveDetails.getString("startTimestamp", "");
        }
        if (!timestamp.isEmpty()) {
            return timestamp;
        } else if (getStreamType() == StreamType.LIVE_STREAM) {
            // this should never be reached, but a live stream without upload date is valid
            return null;
        }

        final var textObject = getVideoPrimaryInfoRenderer().getObject("dateText");
        final String rendererDateText = getTextFromObject(textObject);
        if (rendererDateText == null) {
            return null;
        } else if (rendererDateText.startsWith(PREMIERED_ON)) { // Premiered on 21 Feb 2020
            return rendererDateText.substring(PREMIERED_ON.length());
        } else if (rendererDateText.startsWith(PREMIERED)) {
            // Premiered 20 hours ago / Premiered Feb 21, 2020
            return rendererDateText.substring(PREMIERED.length());
        } else {
            return rendererDateText;
        }
    }

    @Override
    public DateWrapper getUploadDate() throws ParsingException {
        final String dateText = getTextualUploadDate();
        try {
            return DateWrapper.fromOffsetDateTime(dateText);
        } catch (final ParsingException e) {
            // Try other patterns first
        }

        try { // Premiered 20 hours ago
            final var localization = new Localization("en");
            return TimeAgoPatternsManager.getTimeAgoParserFor(localization).parse(dateText);
        } catch (final ParsingException e) {
            // Try other patterns first
        }

        return parseOptionalDate(dateText, "MMM dd, yyyy")
                .or(() -> parseOptionalDate(dateText, "dd MMM yyyy"))
                .map(date -> new DateWrapper(date.atStartOfDay(), true))
                .orElseThrow(() ->
                    new ParsingException("Could not parse upload date \"" + dateText + "\""));
    }

    private Optional<LocalDate> parseOptionalDate(final String date, final String pattern) {
        try {
            // TODO: this parses English formatted dates only, we need a better approach to parse
            // the textual date
            final var formatter = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH);
            return Optional.of(LocalDate.parse(date, formatter));
        } catch (final DateTimeParseException e) {
            return Optional.empty();
        }
    }

    @Nonnull
    @Override
    public List<Image> getThumbnails() throws ParsingException {
        assertPageFetched();
        try {
            return getImagesFromThumbnailsArray(playerResponse.getObject("videoDetails")
                    .getObject("thumbnail")
                    .getArray("thumbnails"));
        } catch (final Exception e) {
            throw new ParsingException("Could not get thumbnails");
        }
    }

    @Nonnull
    @Override
    public Description getDescription() throws ParsingException {
        assertPageFetched();
        // Description with more info on links
        final String videoSecondaryInfoRendererDescription = getTextFromObject(
                getVideoSecondaryInfoRenderer().getObject("description"),
                true);
        if (!isNullOrEmpty(videoSecondaryInfoRendererDescription)) {
            return new Description(videoSecondaryInfoRendererDescription, Description.HTML);
        }

        final String attributedDescription = attributedDescriptionToHtml(
                getVideoSecondaryInfoRenderer().getObject("attributedDescription"));
        if (!isNullOrEmpty(attributedDescription)) {
            return new Description(attributedDescription, Description.HTML);
        }

        String description = playerResponse.getObject("videoDetails")
                .getString("shortDescription");
        if (description == null) {
            final JsonObject descriptionObject = playerMicroFormatRenderer.getObject("description");
            description = getTextFromObject(descriptionObject);
        }

        // Raw non-html description
        return new Description(description, Description.PLAIN_TEXT);
    }

    @Override
    public int getAgeLimit() throws ParsingException {
        if (ageLimit != -1) {
            return ageLimit;
        }

        final boolean ageRestricted = getVideoSecondaryInfoRenderer()
                .getObject("metadataRowContainer")
                .getObject("metadataRowContainerRenderer")
                .getArray("rows")
                .stream()
                // Only JsonObjects allowed
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .flatMap(metadataRow -> metadataRow
                        .getObject("metadataRowRenderer")
                        .getArray("contents")
                        .stream()
                        // Only JsonObjects allowed
                        .filter(JsonObject.class::isInstance)
                        .map(JsonObject.class::cast))
                .flatMap(content -> content
                        .getArray("runs")
                        .stream()
                        // Only JsonObjects allowed
                        .filter(JsonObject.class::isInstance)
                        .map(JsonObject.class::cast))
                .map(run -> run.getString("text", ""))
                .anyMatch(rowText -> rowText.contains("Age-restricted"));

        ageLimit = ageRestricted ? 18 : NO_AGE_LIMIT;
        return ageLimit;
    }

    @Override
    public long getLength() throws ParsingException {
        assertPageFetched();

        try {
            final String duration = playerResponse
                    .getObject("videoDetails")
                    .getString("lengthSeconds");
            return Long.parseLong(duration);
        } catch (final Exception e) {
            return getDurationFromFirstAdaptiveFormat(Arrays.asList(
                    visionOsStreamingData, androidStreamingData, html5StreamingData,
                    iosStreamingData));
        }
    }

    private int getDurationFromFirstAdaptiveFormat(@Nonnull final List<JsonObject> streamingDatas)
            throws ParsingException {
        for (final JsonObject streamingData : streamingDatas) {
            final JsonArray adaptiveFormats = streamingData.getArray(ADAPTIVE_FORMATS);
            if (adaptiveFormats.isEmpty()) {
                continue;
            }

            final String durationMs = adaptiveFormats.getObject(0)
                    .getString("approxDurationMs");
            try {
                return Math.round(Long.parseLong(durationMs) / 1000f);
            } catch (final NumberFormatException ignored) {
            }
        }

        throw new ParsingException("Could not get duration");
    }

    /**
     * Attempts to parse (and return) the offset to start playing the video from.
     *
     * @return the offset (in seconds), or 0 if no timestamp is found.
     */
    @Override
    public long getTimeStamp() throws ParsingException {
        final long timestamp =
                getTimestampSeconds("((#|&|\\?)t=\\d*h?\\d*m?\\d+s?)");

        if (timestamp == -2) {
            // Regex for timestamp was not found
            return 0;
        }
        return timestamp;
    }

    @Override
    public long getViewCount() throws ParsingException {
        String views = getTextFromObject(getVideoPrimaryInfoRenderer().getObject("viewCount")
                .getObject("videoViewCountRenderer").getObject("viewCount"));

        if (isNullOrEmpty(views)) {
            views = playerResponse.getObject("videoDetails").getString("viewCount");

            if (isNullOrEmpty(views)) {
                throw new ParsingException("Could not get view count");
            }
        }

        if (views.toLowerCase().contains("no views")) {
            return 0;
        }

        return Long.parseLong(Utils.removeNonDigitCharacters(views));
    }

    @Override
    public long getLikeCount() throws ParsingException {
        assertPageFetched();

        // If ratings are not allowed, there is no like count available
        if (!playerResponse.getObject("videoDetails").getBoolean("allowRatings")) {
            return -1L;
        }

        final JsonArray topLevelButtons = getVideoPrimaryInfoRenderer()
                .getObject("videoActions")
                .getObject("menuRenderer")
                .getArray("topLevelButtons");

        try {
            return parseLikeCountFromLikeButtonViewModel(topLevelButtons);
        } catch (final ParsingException ignored) {
            // A segmentedLikeDislikeButtonRenderer could be returned instead of a
            // segmentedLikeDislikeButtonViewModel, so ignore extraction errors relative to
            // segmentedLikeDislikeButtonViewModel object
        }

        try {
            return parseLikeCountFromLikeButtonRenderer(topLevelButtons);
        } catch (final ParsingException e) {
            throw new ParsingException("Could not get like count", e);
        }
    }

    private static long parseLikeCountFromLikeButtonRenderer(
            @Nonnull final JsonArray topLevelButtons) throws ParsingException {
        String likesString = null;
        final JsonObject likeToggleButtonRenderer = topLevelButtons.stream()
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .map(button -> button.getObject("segmentedLikeDislikeButtonRenderer")
                        .getObject("likeButton")
                        .getObject("toggleButtonRenderer"))
                .filter(toggleButtonRenderer -> !isNullOrEmpty(toggleButtonRenderer))
                .findFirst()
                .orElse(null);

        if (likeToggleButtonRenderer != null) {
            // Use one of the accessibility strings available (this one has the same path as the
            // one used for comments' like count extraction)
            likesString = likeToggleButtonRenderer.getObject("accessibilityData")
                    .getObject("accessibilityData")
                    .getString("label");

            // Use the other accessibility string available which contains the exact like count
            if (likesString == null) {
                likesString = likeToggleButtonRenderer.getObject("accessibility")
                        .getString("label");
            }

            // Last method: use the defaultText's accessibility data, which contains the exact like
            // count too, except when it is equal to 0, where a localized string is returned instead
            if (likesString == null) {
                likesString = likeToggleButtonRenderer.getObject("defaultText")
                        .getObject("accessibility")
                        .getObject("accessibilityData")
                        .getString("label");
            }

            // This check only works with English localizations!
            if (likesString != null && likesString.toLowerCase().contains("no likes")) {
                return 0;
            }
        }

        // If ratings are allowed and the likes string is null, it means that we couldn't extract
        // the full like count from accessibility data
        if (likesString == null) {
            throw new ParsingException("Could not get like count from accessibility data");
        }

        try {
            return Long.parseLong(Utils.removeNonDigitCharacters(likesString));
        } catch (final NumberFormatException e) {
            throw new ParsingException("Could not parse \"" + likesString + "\" as a long", e);
        }
    }

    private static long parseLikeCountFromLikeButtonViewModel(
            @Nonnull final JsonArray topLevelButtons) throws ParsingException {
        // Try first with the current video actions buttons data structure
        final JsonObject likeToggleButtonViewModel = topLevelButtons.stream()
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .map(button -> button.getObject("segmentedLikeDislikeButtonViewModel")
                        .getObject("likeButtonViewModel")
                        .getObject("likeButtonViewModel")
                        .getObject("toggleButtonViewModel")
                        .getObject("toggleButtonViewModel")
                        .getObject("defaultButtonViewModel")
                        .getObject("buttonViewModel"))
                .filter(buttonViewModel -> !isNullOrEmpty(buttonViewModel))
                .findFirst()
                .orElse(null);

        if (likeToggleButtonViewModel == null) {
            throw new ParsingException("Could not find buttonViewModel object");
        }

        final String accessibilityText = likeToggleButtonViewModel.getString("accessibilityText");
        if (accessibilityText == null) {
            throw new ParsingException("Could not find buttonViewModel's accessibilityText string");
        }

        // The like count is always returned as a number in this element, even for videos with no
        // likes
        try {
            return Long.parseLong(Utils.removeNonDigitCharacters(accessibilityText));
        } catch (final NumberFormatException e) {
            throw new ParsingException(
                    "Could not parse \"" + accessibilityText + "\" as a long", e);
        }
    }

    @Nonnull
    @Override
    public String getUploaderUrl() throws ParsingException {
        assertPageFetched();

        // Don't use the id in the videoSecondaryRenderer object to get real id of the uploader
        // The difference between the real id of the channel and the displayed id is especially
        // visible for music channels and autogenerated channels.
        final String uploaderId = playerResponse.getObject("videoDetails").getString("channelId");
        if (!isNullOrEmpty(uploaderId)) {
            return YoutubeChannelLinkHandlerFactory.getInstance().getUrl("channel/" + uploaderId);
        }

        throw new ParsingException("Could not get uploader url");
    }

    @Nonnull
    @Override
    public String getUploaderName() throws ParsingException {
        assertPageFetched();

        // Don't use the name in the videoSecondaryRenderer object to get real name of the uploader
        // The difference between the real name of the channel and the displayed name is especially
        // visible for music channels and autogenerated channels.
        final String uploaderName = playerResponse.getObject("videoDetails").getString("author");
        if (isNullOrEmpty(uploaderName)) {
            throw new ParsingException("Could not get uploader name");
        }

        return uploaderName;
    }

    @Override
    public boolean isUploaderVerified() throws ParsingException {
        final JsonObject videoOwnerRenderer = getVideoSecondaryInfoRenderer()
                        .getObject("owner")
                        .getObject("videoOwnerRenderer");

        if (videoOwnerRenderer.has("badges")) {
            return YoutubeParsingHelper.isVerified(videoOwnerRenderer
                .getArray("badges"));
        }


        final JsonObject channel = YoutubeParsingHelper.getFirstCollaborator(
            videoOwnerRenderer.getObject("navigationEndpoint"));
        if (channel == null) {
            return false;
        }

        return YoutubeParsingHelper.hasArtistOrVerifiedIconBadgeAttachment(
            channel.getObject("title").getArray("attachmentRuns"));
    }

    @Nonnull
    @Override
    public List<Image> getUploaderAvatars() throws ParsingException {
        assertPageFetched();
        final JsonObject owner = getVideoSecondaryInfoRenderer().getObject("owner")
                        .getObject("videoOwnerRenderer");

        final List<Image> imageList;
        if (owner.has("avatarStack")) {
            imageList = getImagesFromThumbnailsArray(
                owner.getObject("avatarStack").getObject("avatarStackViewModel")
                    .getArray("avatars")
                    // only consider the first collaborator, which is the video owner
                    .getObject(0)
                    .getObject("avatarViewModel")
                    .getObject("image")
                    .getArray("sources"));
        } else {
            imageList = getImagesFromThumbnailsArray(
                owner.getObject("thumbnail").getArray("thumbnails"));
        }

        if (imageList.isEmpty() && ageLimit == NO_AGE_LIMIT) {
            throw new ParsingException("Could not get uploader avatars");
        }

        return imageList;
    }

    @Override
    public long getUploaderSubscriberCount() throws ParsingException {
        final JsonObject videoOwnerRenderer = JsonUtils.getObject(videoSecondaryInfoRenderer,
                "owner.videoOwnerRenderer");

        String subscriberCountText = null;
        if (videoOwnerRenderer.has("subscriberCountText")) {
            subscriberCountText = getTextFromObject(videoOwnerRenderer
                .getObject("subscriberCountText"));
        } else {
            final String content = YoutubeParsingHelper.getFirstCollaborator(
                videoOwnerRenderer.getObject("navigationEndpoint")
            ).getObject("subtitle").getString("content");
            subscriberCountText = content.split("•")[1];
        }

        if (isNullOrEmpty(subscriberCountText)) {
            return UNKNOWN_SUBSCRIBER_COUNT;
        }

        try {
            return Utils.mixedNumberWordToLong(subscriberCountText);
        } catch (final NumberFormatException e) {
            throw new ParsingException("Could not get uploader subscriber count", e);
        }
    }

    @Nonnull
    @Override
    public String getDashMpdUrl() throws ParsingException {
        assertPageFetched();

        // There is no DASH manifest available with the iOS client.
        // Prefer Android client, fall back to HTML5 (embedded or TV) and
        // finally to VISIONOS, the tokenless primary streaming client.
        return getManifestUrl(
                "dash",
                Arrays.asList(
                        new Pair<>(androidStreamingData, androidStreamingUrlsPoToken),
                        new Pair<>(html5StreamingData, html5StreamingUrlsPoToken),
                        new Pair<>(visionOsStreamingData, null)),
                // Return version 7 of the DASH manifest, which is the latest one, reducing
                // manifest size and allowing playback with some DASH players
                "mpd_version=7");
    }

    @Nonnull
    @Override
    public String getHlsUrl() throws ParsingException {
        assertPageFetched();

        // Return HLS manifest of the iOS client first because on livestreams, the HLS manifest
        // returned has separated audio and video streams and poTokens requirement do not seem to
        // impact HLS formats (if a poToken is provided, it is added)
        // Also, on videos, non-iOS clients don't have an HLS manifest URL in their player response
        // unless a Safari macOS user agent is used.
        // VISIONOS is added last as the tokenless fallback used on the common path.
        return getManifestUrl(
                "hls",
                Arrays.asList(
                        new Pair<>(iosStreamingData, iosStreamingUrlsPoToken),
                        new Pair<>(androidStreamingData, androidStreamingUrlsPoToken),
                        new Pair<>(html5StreamingData, html5StreamingUrlsPoToken),
                        new Pair<>(visionOsStreamingData, null)),
                "");
    }

    @Nonnull
    private static String getManifestUrl(
            @Nonnull final String manifestType,
            @Nonnull final List<Pair<JsonObject, String>> streamingDataObjects,
            @Nonnull final String partToAppendToManifestUrlEnd) {
        final String manifestKey = manifestType + "ManifestUrl";

        for (final Pair<JsonObject, String> streamingDataObj : streamingDataObjects) {
            if (streamingDataObj.getFirst() != null) {
                final String manifestUrl = streamingDataObj.getFirst().getString(manifestKey);
                if (isNullOrEmpty(manifestUrl)) {
                    continue;
                }

                // If poToken is not null, add it to manifest URL
                if (streamingDataObj.getSecond() == null) {
                    return manifestUrl + "?" + partToAppendToManifestUrlEnd;
                } else {
                    return manifestUrl + "?pot=" + streamingDataObj.getSecond() + "&"
                            + partToAppendToManifestUrlEnd;
                }
            }
        }

        return "";
    }

    @Override
    public List<AudioStream> getAudioStreams() throws ExtractionException {
        assertPageFetched();
        return getItags(ADAPTIVE_FORMATS, ItagItem.ItagType.AUDIO,
                getAudioStreamBuilderHelper(), "audio");
    }

    @Override
    public List<VideoStream> getVideoStreams() throws ExtractionException {
        assertPageFetched();
        return getItags(FORMATS, ItagItem.ItagType.VIDEO,
                getVideoStreamBuilderHelper(false), "video");
    }

    @Override
    public List<VideoStream> getVideoOnlyStreams() throws ExtractionException {
        assertPageFetched();
        return getItags(ADAPTIVE_FORMATS, ItagItem.ItagType.VIDEO_ONLY,
                getVideoStreamBuilderHelper(true), "video-only");
    }

    @Override
    @Nonnull
    public List<SubtitlesStream> getSubtitlesDefault() throws ParsingException {
        return getSubtitles(MediaFormat.TTML);
    }

    @Override
    @Nonnull
    public List<SubtitlesStream> getSubtitles(final MediaFormat format) throws ParsingException {
        assertPageFetched();

        // We cannot store the subtitles list because the media format may change
        final List<SubtitlesStream> subtitlesToReturn = new ArrayList<>();
        final JsonArray captionsArray = playerCaptionsTracklistRenderer.getArray("captionTracks");
        // TODO: use this to apply auto translation to different language from a source language
        // final JsonArray autoCaptionsArray = renderer.getArray("translationLanguages");

        for (int i = 0; i < captionsArray.size(); i++) {
            final String languageCode = captionsArray.getObject(i).getString("languageCode");
            final String baseUrl = captionsArray.getObject(i).getString("baseUrl");
            final String vssId = captionsArray.getObject(i).getString("vssId");

            if (languageCode != null && baseUrl != null && vssId != null) {
                final boolean isAutoGenerated = vssId.startsWith("a.");
                final String cleanUrl = baseUrl
                        // Remove preexisting format if exists
                        .replaceAll("&fmt=[^&]*", "")
                        // Remove translation language
                        .replaceAll("&tlang=[^&]*", "");

                subtitlesToReturn.add(new SubtitlesStream.Builder()
                        .setContent(cleanUrl + "&fmt=" + format.getSuffix(), true)
                        .setMediaFormat(format)
                        .setLanguageCode(languageCode)
                        .setAutoGenerated(isAutoGenerated)
                        .build());
            }
        }

        return subtitlesToReturn;
    }

    @Override
    public StreamType getStreamType() {
        assertPageFetched();

        return streamType;
    }

    private void setStreamType() {
        final JsonObject videoDetails = playerResponse.getObject("videoDetails");
        final JsonObject liveBroadcastDetails =
                playerMicroFormatRenderer.getObject("liveBroadcastDetails");

        final boolean hasLiveStreamability =
                playerResponse.getObject(PLAYABILITY_STATUS).has("liveStreamability");
        final boolean hasLiveStartTimestamp =
                !liveBroadcastDetails.getString("startTimestamp", "").isEmpty();
        final boolean hasLiveEndTimestamp =
                !liveBroadcastDetails.getString("endTimestamp", "").isEmpty();
        final boolean videoDetailsIsLive = videoDetails.getBoolean("isLive", false);
        final boolean videoDetailsIsPostLiveDvr =
                videoDetails.getBoolean("isPostLiveDvr", false);
        final boolean isLive = videoDetailsIsLive
                || (hasLiveStartTimestamp && !hasLiveEndTimestamp);
        // Only treat as POST_LIVE_STREAM when YouTube itself marks it as a post-live DVR stream
        // (i.e. the DVR window is still open and the content is served as DASH segments). Videos
        // whose live broadcast merely ended in the past are commonly re-encoded into a regular
        // progressive MP4 — those must go through the VIDEO_STREAM path, otherwise the DASH
        // manifest creator tries to fetch a segment whose body is the entire video file.
        final boolean isPostLiveDvr = videoDetailsIsPostLiveDvr;

        // System.err.println("setStreamType: hasLiveStreamability=" + hasLiveStreamability
        //         + " hasLiveStartTimestamp=" + hasLiveStartTimestamp
        //         + " hasLiveEndTimestamp=" + hasLiveEndTimestamp
        //         + " videoDetails.isLive=" + videoDetailsIsLive
        //         + " videoDetails.isPostLiveDvr=" + videoDetailsIsPostLiveDvr
        //         + " => isLive=" + isLive + " isPostLiveDvr=" + isPostLiveDvr);

        if (hasLiveStreamability || isLive) {
            streamType = StreamType.LIVE_STREAM;
        } else if (isPostLiveDvr) {
            streamType = StreamType.POST_LIVE_STREAM;
        } else {
            streamType = StreamType.VIDEO_STREAM;
        }
    }

    @Nullable
    @Override
    public MultiInfoItemsCollector getRelatedItems() throws ExtractionException {
        assertPageFetched();

        if (getAgeLimit() != NO_AGE_LIMIT) {
            return null;
        }

        try {
            final MultiInfoItemsCollector collector = new MultiInfoItemsCollector(getServiceId());
            collectRelatedItemsFrom(collector, getInitialRelatedItems());
            return collector;
        } catch (final Exception e) {
            throw new ParsingException("Could not get related videos", e);
        }
    }

    @Nullable
    @Override
    public Page getRelatedItemsNextPage() throws ExtractionException {
        assertPageFetched();

        if (getAgeLimit() != NO_AGE_LIMIT) {
            return null;
        }

        try {
            return getNextRelatedItemsPageFrom(getInitialRelatedItems());
        } catch (final Exception e) {
            throw new ParsingException("Could not get related videos next page", e);
        }
    }

    @Nonnull
    @Override
    public ListExtractor.InfoItemsPage<InfoItem> getRelatedItemsPage(final Page page)
            throws IOException, ExtractionException {
        if (page == null || isNullOrEmpty(page.getId())) {
            throw new IllegalArgumentException("Page doesn't have the continuation.");
        }

        final Localization localization = getExtractorLocalization();
        final byte[] body = JsonWriter.string(
                prepareDesktopJsonBuilder(localization, getExtractorContentCountry())
                        .value("continuation", page.getId())
                        .done())
                .getBytes(StandardCharsets.UTF_8);
        final JsonObject response = getJsonPostResponse(NEXT, body, localization);
        final JsonArray continuationItems = getRelatedItemsContinuationItems(response);

        final MultiInfoItemsCollector collector = new MultiInfoItemsCollector(getServiceId());
        collectRelatedItemsFrom(collector, continuationItems);
        return new ListExtractor.InfoItemsPage<>(collector,
                getNextRelatedItemsPageFrom(continuationItems));
    }

    @Nonnull
    private JsonArray getInitialRelatedItems() {
        return nextResponse
                .getObject("contents")
                .getObject("twoColumnWatchNextResults")
                .getObject("secondaryResults")
                .getObject("secondaryResults")
                .getArray("results");
    }

    private void collectRelatedItemsFrom(@Nonnull final MultiInfoItemsCollector collector,
                                         @Nonnull final JsonArray items)
            throws ParsingException {
        final TimeAgoParser timeAgoParser = getTimeAgoParser();
        items.stream()
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .map(result -> getRelatedInfoItemExtractor(result, timeAgoParser))
                .filter(Objects::nonNull)
                .forEach(collector::commit);
    }

    @Nullable
    private InfoItemExtractor getRelatedInfoItemExtractor(
            @Nonnull final JsonObject result,
            @Nonnull final TimeAgoParser timeAgoParser) {
        if (result.has("compactVideoRenderer")) {
            return new YoutubeStreamInfoItemExtractor(
                    result.getObject("compactVideoRenderer"), timeAgoParser);
        } else if (result.has("compactRadioRenderer")) {
            return new YoutubeMixOrPlaylistInfoItemExtractor(
                    result.getObject("compactRadioRenderer"));
        } else if (result.has("compactPlaylistRenderer")) {
            return new YoutubeMixOrPlaylistInfoItemExtractor(
                    result.getObject("compactPlaylistRenderer"));
        } else if (result.has("lockupViewModel")) {
            final JsonObject lockupViewModel = result.getObject("lockupViewModel");
            final String contentType = lockupViewModel.getString("contentType");
            if ("LOCKUP_CONTENT_TYPE_PLAYLIST".equals(contentType)
                    || "LOCKUP_CONTENT_TYPE_PODCAST".equals(contentType)) {
                return new YoutubeMixOrPlaylistLockupInfoItemExtractor(lockupViewModel);
            } else if ("LOCKUP_CONTENT_TYPE_VIDEO".equals(contentType)) {
                return new YoutubeStreamInfoItemLockupExtractor(lockupViewModel, timeAgoParser);
            }
        }
        return null;
    }

    @Nonnull
    private JsonArray getRelatedItemsContinuationItems(@Nonnull final JsonObject response) {
        for (final String actionsKey : List.of("onResponseReceivedEndpoints",
                "onResponseReceivedActions", "onResponseReceivedCommands")) {
            final JsonArray actions = response.getArray(actionsKey);
            for (int i = actions.size() - 1; i >= 0; i--) {
                if (!(actions.get(i) instanceof JsonObject)) {
                    continue;
                }

                final JsonArray continuationItems = getContinuationItemsFromAction(
                        actions.getObject(i));
                if (!continuationItems.isEmpty()) {
                    return continuationItems;
                }
            }
        }

        return new JsonArray();
    }

    @Nonnull
    private JsonArray getContinuationItemsFromAction(@Nonnull final JsonObject action) {
        if (action.has("reloadContinuationItemsCommand")) {
            return action.getObject("reloadContinuationItemsCommand")
                    .getArray("continuationItems");
        } else if (action.has("appendContinuationItemsAction")) {
            return action.getObject("appendContinuationItemsAction")
                    .getArray("continuationItems");
        }

        return new JsonArray();
    }

    @Nullable
    private Page getNextRelatedItemsPageFrom(@Nonnull final JsonArray items)
            throws ParsingException {
        if (items.isEmpty()) {
            return null;
        }

        final Object lastItem = items.get(items.size() - 1);
        if (!(lastItem instanceof JsonObject)) {
            return null;
        }

        final JsonObject continuationItemRenderer =
                ((JsonObject) lastItem).getObject("continuationItemRenderer");
        if (isNullOrEmpty(continuationItemRenderer)) {
            return null;
        }

        final String continuation;
        if (continuationItemRenderer.has("button")) {
            continuation = continuationItemRenderer.getObject("button")
                    .getObject("buttonRenderer")
                    .getObject("command")
                    .getObject("continuationCommand")
                    .getString("token");
        } else {
            continuation = continuationItemRenderer.getObject("continuationEndpoint")
                    .getObject("continuationCommand")
                    .getString("token");
        }

        if (isNullOrEmpty(continuation)) {
            return null;
        }

        return new Page(getUrl(), continuation);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getErrorMessage() {
        try {
            return getTextFromObject(playerResponse.getObject(PLAYABILITY_STATUS)
                    .getObject("errorScreen").getObject("playerErrorMessageRenderer")
                    .getObject("reason"));
        } catch (final NullPointerException e) {
            return null; // No error message
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Fetch page
    //////////////////////////////////////////////////////////////////////////*/

    private static final String FORMATS = "formats";
    private static final String ADAPTIVE_FORMATS = "adaptiveFormats";
    private static final String STREAMING_DATA = "streamingData";
    private static final String NEXT = "next";
    private static final String SIGNATURE_CIPHER = "signatureCipher";
    private static final String CIPHER = "cipher";
    private static final String PLAYER_CAPTIONS_TRACKLIST_RENDERER
            = "playerCaptionsTracklistRenderer";
    private static final String CAPTIONS = "captions";
    private static final String PLAYABILITY_STATUS = "playabilityStatus";

    @Override
    public void onFetchPage(@Nonnull final Downloader downloader)
            throws IOException, ExtractionException {
        ytTraceStartNanos = System.nanoTime();
        final String videoId = getId();
        ytLog("onFetchPage.start videoId=" + videoId);

        final Localization localization = getExtractorLocalization();
        final ContentCountry contentCountry = getExtractorContentCountry();

        final PoTokenProvider poTokenProviderInstance = poTokenProvider;
        final boolean noPoTokenProviderSet = poTokenProviderInstance == null;

        final FutureTask<JsonObject> nextResponseTask =
                fetchNextResponseAsync(localization, contentCountry, videoId);

        // The player-client fetches are independent network requests writing to separate
        // response fields, so we run them concurrently instead of one after another. This turns
        // the extractor's network cost from the SUM of every client into the slowest single one.
        // Only the HTML5/WEB client populates the metadata fields (playerResponse,
        // playerMicroFormatRenderer) that setStreamType() and the metadata getters need, so we
        // join it first. The ANDROID_VR and ANDROID clients swallow their own exceptions, so the
        // tasks below never throw; only the HTML5 task can surface an ExtractionException.
        final long html5Start = System.nanoTime();
        final FutureTask<Void> html5Task = runAsync("YoutubeStreamExtractor-html5", () -> {
            fetchHtml5Client(localization, contentCountry, videoId, poTokenProviderInstance);
            ytLogStep("fetchHtml5Client", html5Start);
            return null;
        });

        // VISIONOS is the tokenless primary client. ANDROID_VR was removed here after YouTube
        // began returning 403 for every one of its formats on 2026-08-17.
        final long visionOsStart = System.nanoTime();
        final FutureTask<Void> visionOsTask = runAsync("YoutubeStreamExtractor-visionOs", () -> {
            fetchVisionOsClient(localization, contentCountry, videoId);
            ytLogStep("fetchVisionOsClient", visionOsStart);
            return null;
        });

        // Join HTML5 first (it can throw and provides the metadata setStreamType() needs).
        awaitTask(html5Task);
        setStreamType();
        ytLog("setStreamType type=" + streamType);

        awaitTask(visionOsTask);

        // VISIONOS already returns playable streams and needs no poToken. The plain ANDROID
        // client only adds a few extra format variants, but it requires the WebView-backed
        // poToken (often the single slowest step of the whole extraction). So we only fall back
        // to the ANDROID (and optionally IOS) client when VISIONOS did not yield playable
        // formats, keeping the expensive poToken round trip off the common-case critical path.
        if (!hasPlayableFormats(visionOsStreamingData)) {
            ytLog("visionOs.noFormats fallback=android");
            final long androidStart = System.nanoTime();
            final long androidPoTokenStart = System.nanoTime();
            final PoTokenResult androidPoTokenResult = noPoTokenProviderSet ? null
                    : poTokenProviderInstance.getAndroidClientPoToken(videoId);
            ytLogStep("getAndroidClientPoToken hasToken=" + (androidPoTokenResult != null),
                    androidPoTokenStart);
            fetchAndroidClient(localization, contentCountry, videoId, androidPoTokenResult);
            ytLogStep("fetchAndroidClient", androidStart);

            // Some videos get an unavailable response from VISIONOS and only format
            // metadata from ANDROID. TVHTML5 can supply individual playback URLs in that case.
            if (streamType == StreamType.VIDEO_STREAM && !hasPlayableFormats(html5StreamingData)
                    && hasOnlyFormatMetadata(androidStreamingData)) {
                fetchTvClient(localization, contentCountry, videoId,
                        androidPoTokenResult == null ? null : androidPoTokenResult.visitorData);
            }

            if (fetchIosClient && !hasPlayableFormats(androidStreamingData)
                    && !hasPlayableFormats(html5StreamingData)) {
                final long iosStart = System.nanoTime();
                final PoTokenResult iosPoTokenResult = noPoTokenProviderSet ? null
                        : poTokenProviderInstance.getIosClientPoToken(videoId);
                fetchIosClient(localization, contentCountry, videoId, iosPoTokenResult);
                ytLogStep("fetchIosClient", iosStart);
            }
        } else {
            ytLog("visionOs.hasFormats skipping=android");
        }

        nextResponse = waitForNextResponse(nextResponseTask);

        checkPlayerResponses(videoId);
    }

    private void checkPlayerResponses(final String videoId) throws ExtractionException {
        final boolean anyFormats = hasPlayableFormats(html5StreamingData)
                || hasPlayableFormats(androidStreamingData)
                || hasPlayableFormats(visionOsStreamingData)
                || hasPlayableFormats(iosStreamingData);
        ytLog("onFetchPage.summary videoId=" + videoId
                + " html5=" + hasPlayableFormats(html5StreamingData)
                + " android=" + hasPlayableFormats(androidStreamingData)
                + " visionOs=" + hasPlayableFormats(visionOsStreamingData)
                + " ios=" + hasPlayableFormats(iosStreamingData)
                + " anyFormats=" + anyFormats);
        ytLog("onFetchPage.manifests videoId=" + videoId
                + " html5[hls=" + manifestDiag(html5StreamingData, "hls")
                + ",dash=" + manifestDiag(html5StreamingData, "dash") + "]"
                + " android[hls=" + manifestDiag(androidStreamingData, "hls")
                + ",dash=" + manifestDiag(androidStreamingData, "dash") + "]"
                + " visionOs[hls=" + manifestDiag(visionOsStreamingData, "hls")
                + ",dash=" + manifestDiag(visionOsStreamingData, "dash") + "]"
                + " ios[hls=" + manifestDiag(iosStreamingData, "hls")
                + ",dash=" + manifestDiag(iosStreamingData, "dash") + "]");
        // logPlayerResponse("visionOs", visionOsPlayerResponse);
        // logPlayerResponse("android", androidPlayerResponse);
        if (!anyFormats
                && (isAgeRestrictedPlayerResponse(playerResponse)
                    || isAgeRestrictedPlayerResponse(androidPlayerResponse)
                    || isAgeRestrictedPlayerResponse(visionOsPlayerResponse)
                    || isAgeRestrictedPlayerResponse(iosPlayerResponse))) {
            throw new AgeRestrictedContentException(
                    "This age-restricted video cannot be watched anonymously");
        }

        // If no client returned any playable formats and at least one client reported a
        // LIVE_STREAM_OFFLINE status, the content is a scheduled/upcoming livestream that
        // has not yet started. Surface this as a specific exception so the UI can show a
        // useful message instead of the generic "Could not parse website".
        if (!anyFormats
                && (isLiveStreamOfflinePlayerResponse(playerResponse)
                    || isLiveStreamOfflinePlayerResponse(androidPlayerResponse)
                    || isLiveStreamOfflinePlayerResponse(visionOsPlayerResponse)
                    || isLiveStreamOfflinePlayerResponse(androidVrPlayerResponse)
                    || isLiveStreamOfflinePlayerResponse(iosPlayerResponse))) {
            throw new ContentNotYetAvailableException(
                    "This video is not yet available because it is scheduled"
                            + " for a future release");
        }

        // Preserve geographic restrictions reported by any client. Without this check, the
        // final UNPLAYABLE fallback below turns the specific exception into a generic
        // ContentNotAvailableException, hiding the actual reason from the UI.
        if (!anyFormats
                && (isGeographicallyRestrictedPlayerResponse(playerResponse)
                    || isGeographicallyRestrictedPlayerResponse(androidPlayerResponse)
                    || isGeographicallyRestrictedPlayerResponse(visionOsPlayerResponse)
                    || isGeographicallyRestrictedPlayerResponse(iosPlayerResponse))) {
            throw new GeographicRestrictionException(
                    "This video is not available in the client's country",
                    getAvailableCountries(playerResponse));
        }

        // A generic "unavailable" response from one client does not mean the video was
        // removed when another client provided formats but omitted their playback URLs.
        if (!anyFormats && (hasOnlyFormatMetadata(androidStreamingData)
                || hasOnlyFormatMetadata(visionOsStreamingData)
                || hasOnlyFormatMetadata(html5StreamingData)
                || hasOnlyFormatMetadata(iosStreamingData))) {
            throw new YoutubeMissingStreamUrlsException();
        }

        // If no client returned any playable formats and at least one client reported an
        // UNPLAYABLE / ERROR status (e.g. private, removed, region-blocked, unlisted-and-
        // unavailable), surface it as a ContentNotAvailableException so the UI shows
        // "Video unavailable" instead of the misleading generic "Could not parse website".
        // We run this last because UNPLAYABLE is YouTube's catch-all and we want the more
        // specific exceptions above (age-restricted, scheduled) to win when applicable.
        if (!anyFormats) {
            final String unplayableReason = firstUnplayableReason(playerResponse,
                    visionOsPlayerResponse, androidPlayerResponse, iosPlayerResponse);
            if (unplayableReason != null) {
                throw new ContentNotAvailableException(unplayableReason);
            }
        }
    }

    private FutureTask<JsonObject> fetchNextResponseAsync(
            @Nonnull final Localization localization,
            @Nonnull final ContentCountry contentCountry,
            @Nonnull final String videoId) {
        final long nextStart = System.nanoTime();
        final FutureTask<JsonObject> task = new FutureTask<>(() -> {
            try {
                final JsonObject response = fetchNextResponse(
                        localization, contentCountry, videoId);
                ytLogStep("fetchNext", nextStart);
                return response;
            } catch (final Exception e) {
                ytLogStep("fetchNext.failed " + e.getClass().getSimpleName(), nextStart);
                throw e;
            }
        });
        final Thread thread = new Thread(task, "YoutubeStreamExtractor-next");
        thread.start();
        return task;
    }

    private JsonObject fetchNextResponse(@Nonnull final Localization localization,
                                         @Nonnull final ContentCountry contentCountry,
                                         @Nonnull final String videoId)
            throws IOException, ExtractionException {
        final byte[] nextBody = JsonWriter.string(
                prepareDesktopJsonBuilder(localization, contentCountry)
                        .value(VIDEO_ID, videoId)
                        .value(CONTENT_CHECK_OK, true)
                        .value(RACY_CHECK_OK, true)
                        .done())
                .getBytes(StandardCharsets.UTF_8);
        return getJsonPostResponse(NEXT, nextBody, localization);
    }

    private JsonObject waitForNextResponse(@Nonnull final FutureTask<JsonObject> nextResponseTask)
            throws IOException, ExtractionException {
        try {
            return nextResponseTask.get();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while fetching YouTube next response", e);
        } catch (final ExecutionException e) {
            final Throwable cause = e.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            } else if (cause instanceof ExtractionException) {
                throw (ExtractionException) cause;
            } else if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new ExtractionException("Could not fetch YouTube next response", cause);
        }
    }

    /**
     * Runs a player-client fetch on its own thread so the independent client requests in
     * {@link #onFetchPage(Downloader)} overlap instead of running sequentially.
     */
    private static FutureTask<Void> runAsync(
            @Nonnull final String threadName,
            @Nonnull final java.util.concurrent.Callable<Void> work) {
        final FutureTask<Void> task = new FutureTask<>(work);
        final Thread thread = new Thread(task, threadName);
        thread.start();
        return task;
    }

    /**
     * Joins a fetch task started with {@link #runAsync}, unwrapping the checked exceptions the
     * fetch may have thrown so the caller sees the same exception types as a direct call would.
     */
    private void awaitTask(@Nonnull final FutureTask<Void> task)
            throws IOException, ExtractionException {
        try {
            task.get();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while fetching YouTube player response", e);
        } catch (final ExecutionException e) {
            final Throwable cause = e.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            } else if (cause instanceof ExtractionException) {
                throw (ExtractionException) cause;
            } else if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new ExtractionException("Could not fetch YouTube player response", cause);
        }
    }

    // Lightweight debug logging for the stream-extraction path. Goes to stderr, which on
    // Android is mirrored into logcat (tag "System.err"), so it can be captured with
    // `adb logcat | grep YTSTREAMLOG` while reproducing the slow-loading issue.
    // TODO: comment this out / remove once the degraded-extraction root cause is fully fixed.
    private static void ytLog(final String message) {
        System.err.println("YTSTREAMLOG [" + Thread.currentThread().getName() + "] " + message);
    }

    private void ytLogStep(@Nonnull final String step, final long stepStartNanos) {
        final long now = System.nanoTime();
        final long totalMs = (now - ytTraceStartNanos) / 1_000_000L;
        final long stepMs = (now - stepStartNanos) / 1_000_000L;
        ytLog("timing +" + totalMs + "ms step=" + step + " durationMs=" + stepMs);
    }

    @SuppressWarnings("unused")
    private static void logPlayerResponse(final String client, final JsonObject response) {
        if (response == null) {
            return;
        }
        final JsonObject status = response.getObject(PLAYABILITY_STATUS);
        final JsonObject data = response.getObject(STREAMING_DATA);
        ytLog("playerResponse client=" + client + " status=" + status.getString("status")
                + " reason=" + status.getString("reason")
                + " direct=" + hasPlayableFormats(data)
                + " dataKeys=" + data.keySet()
                + " sabr=" + !isNullOrEmpty(data.getString("serverAbrStreamingUrl")));
    }

    private static String streamingDataDiag(final JsonObject streamingData, final String key) {
        if (streamingData == null) {
            return "NULL";
        }
        return "size=" + streamingData.getArray(key).size();
    }

    // Diagnostic: report whether a streamingData object carries a live HLS/DASH manifest URL.
    private static String manifestDiag(final JsonObject streamingData, final String manifestType) {
        if (streamingData == null) {
            return "NULL";
        }
        final String url = streamingData.getString(manifestType + "ManifestUrl");
        return isNullOrEmpty(url) ? "missing" : "PRESENT";
    }

    @Nullable
    private static String firstUnplayableReason(final JsonObject... responses) {
        for (final JsonObject response : responses) {
            if (response == null) {
                continue;
            }
            final JsonObject ps = response.getObject(PLAYABILITY_STATUS);
            final String status = ps.getString("status", "");
            if ("UNPLAYABLE".equalsIgnoreCase(status)
                    || "ERROR".equalsIgnoreCase(status)) {
                final String reason = ps.getString("reason", "");
                return reason.isEmpty() ? "This video is not available" : reason;
            }
        }
        return null;
    }

    private static boolean isLiveStreamOfflinePlayerResponse(final JsonObject response) {
        if (response == null) {
            return false;
        }
        return "LIVE_STREAM_OFFLINE".equalsIgnoreCase(
                response.getObject(PLAYABILITY_STATUS).getString("status", ""));
    }

    static boolean isGeographicallyRestrictedPlayerResponse(final JsonObject response) {
        if (response == null) {
            return false;
        }
        return isGeographicallyRestrictedPlayabilityStatus(
                response.getObject(PLAYABILITY_STATUS));
    }

    private static boolean isGeographicallyRestrictedPlayabilityStatus(
            @Nonnull final JsonObject playabilityStatus) {
        final String status = playabilityStatus.getString("status", "");
        if (!"UNPLAYABLE".equalsIgnoreCase(status)
                && !"ERROR".equalsIgnoreCase(status)) {
            return false;
        }

        final String reason = playabilityStatus.getString("reason", "");
        final String detailedReason = getTextFromObject(playabilityStatus
                .getObject("errorScreen")
                .getObject("playerErrorMessageRenderer")
                .getObject("subreason"));
        return containsCountryRestriction(reason) || containsCountryRestriction(detailedReason);
    }

    private static boolean containsCountryRestriction(@Nullable final String reason) {
        return reason != null && reason.toLowerCase(Locale.ROOT).contains("country");
    }

    static List<String> getAvailableCountries(final JsonObject response) {
        if (response == null) {
            return Collections.emptyList();
        }
        return response.getObject("microformat")
                .getObject("playerMicroformatRenderer")
                .getArray("availableCountries")
                .stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(countryCode -> countryCode.length() == 2)
                .distinct()
                .collect(Collectors.toList());
    }

    static boolean hasOnlyFormatMetadata(@Nullable final JsonObject data) {
        return data != null && (!data.getArray(FORMATS).isEmpty()
                || !data.getArray(ADAPTIVE_FORMATS).isEmpty()) && !hasPlayableFormats(data);
    }

    static boolean hasPlayableFormats(@Nullable final JsonObject streamingData) {
        if (streamingData == null) {
            return false;
        }
        for (final String key : List.of(FORMATS, ADAPTIVE_FORMATS)) {
            for (final Object entry : streamingData.getArray(key)) {
                if (entry instanceof JsonObject) {
                    final JsonObject format = (JsonObject) entry;
                    if (!isNullOrEmpty(format.getString("url"))
                            || !isNullOrEmpty(format.getString(CIPHER))
                            || !isNullOrEmpty(format.getString(SIGNATURE_CIPHER))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isAgeRestrictedPlayerResponse(final JsonObject response) {
        if (response == null) {
            return false;
        }
        final JsonObject ps = response.getObject(PLAYABILITY_STATUS);
        if (!"login_required".equalsIgnoreCase(ps.getString("status", ""))) {
            return false;
        }
        final String reason = ps.getString("reason", "");
        return reason.contains("age") || reason.contains("inappropriate");
    }

    private static void checkPlayabilityStatus(@Nonnull final JsonObject playabilityStatus,
                                               @Nonnull final JsonObject playerResponse)
            throws ParsingException {
        final String status = playabilityStatus.getString("status");
        if (status == null || status.equalsIgnoreCase("ok")) {
            return;
        }

        final String reason = playabilityStatus.getString("reason");

        if (status.equalsIgnoreCase("login_required")) {
            if (reason == null) {
                final String message = playabilityStatus.getArray("messages").getString(0);
                if (message != null && message.contains("private")) {
                    throw new PrivateContentException("This video is private");
                }
            } else if (reason.contains("age")) {
                throw new AgeRestrictedContentException(
                        "This age-restricted video cannot be watched anonymously");
            }
        }

        if ((status.equalsIgnoreCase("unplayable") || status.equalsIgnoreCase("error"))
                && reason != null) {
            if (isGeographicallyRestrictedPlayabilityStatus(playabilityStatus)) {
                throw new GeographicRestrictionException(
                        "This video is not available in the client's country",
                        getAvailableCountries(playerResponse));
            }

            if (reason.contains("Music Premium")) {
                throw new YoutubeMusicPremiumContentException();
            }

            if (reason.contains("payment")) {
                throw new PaidContentException("This video is a paid video");
            }

            if (reason.contains("members-only")) {
                throw new PaidContentException("This video is only available"
                        + " for members of the channel of this video");
            }

            if (reason.contains("unavailable")) {
                final String detailedErrorMessage = getTextFromObject(playabilityStatus
                        .getObject("errorScreen")
                        .getObject("playerErrorMessageRenderer")
                        .getObject("subreason"));
                if (detailedErrorMessage != null && detailedErrorMessage.contains("country")) {
                    throw new GeographicRestrictionException(
                            "This video is not available in client's country.",
                            getAvailableCountries(playerResponse));
                } else {
                    throw new ContentNotAvailableException(
                            Objects.requireNonNullElse(detailedErrorMessage, reason));
                }
            }

            if (reason.contains("age-restricted")) {
                throw new AgeRestrictedContentException(
                        "This age-restricted video cannot be watched anonymously");
            }
        }

        // "Sign in to confirm that you're not a bot"
        if (reason != null && reason.contains("a bot")) {
            throw new SignInConfirmNotBotException(
                    "YouTube probably temporarily blocked this IP, got error "
                            + status + ": \"" + reason + "\"");
        }

        throw new ContentNotAvailableException("Got error " + status + ": \"" + reason + "\"");
    }

    private void fetchHtml5Client(@Nonnull final Localization localization,
                                  @Nonnull final ContentCountry contentCountry,
                                  @Nonnull final String videoId,
                                  @Nullable final PoTokenProvider poTokenProviderInstance)
            throws IOException, ExtractionException {
        html5Cpn = generateContentPlaybackNonce();

        final JsonObject webPlayerResponse = YoutubeStreamHelper.getWebMetadataPlayerResponse(
                    localization, contentCountry, videoId);

        throwExceptionIfPlayerResponseNotValid(webPlayerResponse, videoId);

        // Save the webPlayerResponse into playerResponse in the case the video cannot be
        // played, so some metadata can be retrieved
        playerResponse = webPlayerResponse;

        // The microformat JSON object of the content is only returned on the WEB client,
        // so we need to store it instead of getting it directly from the playerResponse
        playerMicroFormatRenderer = playerResponse.getObject("microformat")
                .getObject("playerMicroformatRenderer");

        final JsonObject playabilityStatus = webPlayerResponse.getObject(PLAYABILITY_STATUS);

        if (isVideoAgeRestricted(playabilityStatus)) {
            fetchHtml5EmbedClient(localization, contentCountry, videoId,
                    poTokenProviderInstance == null ? null
                            : poTokenProviderInstance.getWebEmbedClientPoToken(videoId));
        } else {
            try {
                checkPlayabilityStatus(playabilityStatus, webPlayerResponse);
            } catch (final ContentNotAvailableException e) {
                if (!isReloadErrorMessage(e.getMessage())
                        && !isReloadPlayabilityStatus(playabilityStatus)) {
                    throw e;
                }
                // System.err.println("YoutubeStreamExtractor: fetchHtml5Client"
                //         + " swallowed reload error: " + e.getMessage());
            }
        }
        // System.err.println("YoutubeStreamExtractor: fetchHtml5Client done"
        //         + " html5StreamingData=" + (html5StreamingData != null ? "set" : "null"));
    }

    private static void throwExceptionIfPlayerResponseNotValid(
            @Nonnull final JsonObject webPlayerResponse,
            @Nonnull final String videoId) throws ExtractionException {
        final String webResponseVideoId = webPlayerResponse
                .getObject("videoDetails").getString("videoId");
        final String webStatus = webPlayerResponse
                .getObject(PLAYABILITY_STATUS).getString("status");
        // System.err.println("YoutubeStreamExtractor: throwExceptionIfPlayerResponseNotValid"
        //         + " requestedVideoId=" + videoId
        //         + " responseVideoId=" + webResponseVideoId
        //         + " status=" + webStatus
        //         + " isNotValid=" + isPlayerResponseNotValid(webPlayerResponse, videoId));
        if (isPlayerResponseNotValid(webPlayerResponse, videoId)) {
            // Check the playability status, as private and deleted videos and invalid video
            // IDs do not return the ID provided in the player response
            // When the requested video is playable and a different video ID is returned, it
            // has the OK playability status, meaning the ExtractionException after this check
            // will be thrown
            final JsonObject playabilityStatus = webPlayerResponse.getObject(PLAYABILITY_STATUS);
            try {
                checkPlayabilityStatus(playabilityStatus, webPlayerResponse);
            } catch (final ContentNotAvailableException e) {
                if (isReloadErrorMessage(e.getMessage())
                        || isReloadPlayabilityStatus(playabilityStatus)) {
                    return;
                }
                throw e;
            }
            throw new ExtractionException("WEB player response is not valid");
        }
    }

    private void fetchHtml5EmbedClient(@Nonnull final Localization localization,
                                       @Nonnull final ContentCountry contentCountry,
                                       @Nonnull final String videoId,
                                       @Nullable final PoTokenResult webEmbedPoTokenResult)
            throws IOException, ExtractionException {
        html5Cpn = generateContentPlaybackNonce();

        final JsonObject webEmbeddedPlayerResponse =
                YoutubeStreamHelper.getWebEmbeddedPlayerResponse(localization, contentCountry,
                        videoId, html5Cpn, webEmbedPoTokenResult,
                        YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId));

        // Save the webEmbeddedPlayerResponse into playerResponse in the case the video cannot be
        // played, so some metadata can be retrieved
        playerResponse = webEmbeddedPlayerResponse;

        // Check if the playability status in the player response, if the age-restriction could not
        // be bypassed, an exception will be thrown
        checkPlayabilityStatus(webEmbeddedPlayerResponse.getObject(PLAYABILITY_STATUS),
                webEmbeddedPlayerResponse);

        if (isPlayerResponseNotValid(webEmbeddedPlayerResponse, videoId)) {
            throw new ExtractionException("WEB_EMBEDDED_PLAYER player response is not valid");
        }

        html5StreamingData = webEmbeddedPlayerResponse.getObject(STREAMING_DATA);
        playerCaptionsTracklistRenderer = webEmbeddedPlayerResponse.getObject(CAPTIONS)
                .getObject(PLAYER_CAPTIONS_TRACKLIST_RENDERER);
        if (webEmbedPoTokenResult != null) {
            html5StreamingUrlsPoToken = webEmbedPoTokenResult.streamingDataPoToken;
        }
    }

    private void fetchTvClient(final Localization localization, final ContentCountry country,
                               final String videoId, @Nullable final String visitorData) {
        final long start = System.nanoTime();
        try {
            final String cpn = generateContentPlaybackNonce();
            final JsonObject response = YoutubeStreamHelper.getTvPlayerResponse(
                    localization, country, videoId, cpn, visitorData);
            final JsonObject data = response.getObject(STREAMING_DATA);
            if (!isPlayerResponseNotValid(response, videoId)
                    && "OK".equals(response.getObject(PLAYABILITY_STATUS).getString("status"))
                    && hasPlayableFormats(data)) {
                // Use the existing HTML5 stream path, keeping WEB metadata and captions.
                html5StreamingData = data;
                html5Cpn = cpn;
                html5StreamingUrlsPoToken = null;
            }
        } catch (final IOException | ExtractionException e) {
            // An optional client failure must not mask a more specific playability error.
            ytLog("fetchTvClient.failed " + e.getClass().getSimpleName());
        }
        ytLogStep("fetchTvClient", start);
    }

    private void fetchAndroidClient(@Nonnull final Localization localization,
                                    @Nonnull final ContentCountry contentCountry,
                                    @Nonnull final String videoId,
                                    @Nullable final PoTokenResult androidPoTokenResult) {
        try {
            androidCpn = generateContentPlaybackNonce();

            final JsonObject androidResponse = YoutubeStreamHelper.getAndroidPlayerResponse(
                    contentCountry, localization, videoId, androidCpn, androidPoTokenResult);

            final String androidStatus = androidResponse
                    .getObject(PLAYABILITY_STATUS).getString("status");
            ytLog("fetchAndroidClient.response status=" + androidStatus
                    + " hasPot=" + (androidPoTokenResult != null)
                    + " isNotValid=" + isPlayerResponseNotValid(androidResponse, videoId));

            if (!isPlayerResponseNotValid(androidResponse, videoId)) {
                this.androidPlayerResponse = androidResponse;
                androidStreamingData = androidResponse.getObject(STREAMING_DATA);
                ytLog("fetchAndroidClient.streamingData"
                        + " formats=" + (androidStreamingData != null
                            ? androidStreamingData.getArray("formats").size() : -1)
                        + " adaptiveFormats=" + (androidStreamingData != null
                            ? androidStreamingData.getArray("adaptiveFormats").size() : -1));

                if (isNullOrEmpty(playerCaptionsTracklistRenderer)) {
                    playerCaptionsTracklistRenderer =
                            androidResponse.getObject(CAPTIONS)
                                    .getObject(PLAYER_CAPTIONS_TRACKLIST_RENDERER);
                }

                if (androidPoTokenResult != null) {
                    androidStreamingUrlsPoToken = androidPoTokenResult.streamingDataPoToken;
                }
            }
        } catch (final Exception e) {
            // Ignore exceptions related to ANDROID client fetch or parsing, as it is not
            // compulsory to play contents
            ytLog("fetchAndroidClient.failed "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void fetchAndroidVrClient(@Nonnull final Localization localization,
                                     @Nonnull final ContentCountry contentCountry,
                                     @Nonnull final String videoId) {
        try {
            androidVrCpn = generateContentPlaybackNonce();

            final JsonObject vrPlayerResponse = YoutubeStreamHelper.getAndroidVrPlayerResponse(
                    contentCountry, localization, videoId, androidVrCpn);

            final String vrStatus = vrPlayerResponse
                    .getObject(PLAYABILITY_STATUS).getString("status");
            ytLog("fetchAndroidVrClient.response status=" + vrStatus
                    + " isNotValid=" + isPlayerResponseNotValid(vrPlayerResponse, videoId));

            if (!isPlayerResponseNotValid(vrPlayerResponse, videoId)) {
                this.androidVrPlayerResponse = vrPlayerResponse;
                androidVrStreamingData = vrPlayerResponse.getObject(STREAMING_DATA);
                ytLog("fetchAndroidVrClient.streamingData"
                        + " formats=" + (androidVrStreamingData != null
                            ? androidVrStreamingData.getArray("formats").size() : -1)
                        + " adaptiveFormats=" + (androidVrStreamingData != null
                            ? androidVrStreamingData.getArray("adaptiveFormats").size() : -1));

                if (isNullOrEmpty(playerCaptionsTracklistRenderer)) {
                    playerCaptionsTracklistRenderer =
                            vrPlayerResponse.getObject(CAPTIONS)
                                    .getObject(PLAYER_CAPTIONS_TRACKLIST_RENDERER);
                }
                // No poToken needed for ANDROID_VR
            }
        } catch (final Exception e) {
            // Ignore exceptions related to ANDROID_VR client fetch or parsing, as it is not
            // compulsory to play contents (falls back to ANDROID client)
            ytLog("fetchAndroidVrClient.failed "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void fetchVisionOsClient(@Nonnull final Localization localization,
                                     @Nonnull final ContentCountry contentCountry,
                                     @Nonnull final String videoId) {
        try {
            visionOsCpn = generateContentPlaybackNonce();
            final JsonObject response = YoutubeStreamHelper.getVisionOsPlayerResponse(
                    contentCountry, localization, videoId, visionOsCpn);

            if (!isPlayerResponseNotValid(response, videoId)) {
                visionOsPlayerResponse = response;
                visionOsStreamingData = response.getObject(STREAMING_DATA);
                if (isNullOrEmpty(playerCaptionsTracklistRenderer)) {
                    playerCaptionsTracklistRenderer = response.getObject(CAPTIONS)
                            .getObject(PLAYER_CAPTIONS_TRACKLIST_RENDERER);
                }
            }
        } catch (final Exception e) {
            // The Android client below remains the fallback if VISIONOS changes or is unavailable.
            ytLog("fetchVisionOsClient.failed "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void fetchIosClient(@Nonnull final Localization localization,
                                @Nonnull final ContentCountry contentCountry,
                                @Nonnull final String videoId,
                                @Nullable final PoTokenResult iosPoTokenResult) {
        try {
            iosCpn = generateContentPlaybackNonce();

            final JsonObject iosResponse = YoutubeStreamHelper.getIosPlayerResponse(
                    contentCountry, localization, videoId, iosCpn, iosPoTokenResult);

            if (!isPlayerResponseNotValid(iosResponse, videoId)) {
                this.iosPlayerResponse = iosResponse;
                iosStreamingData = iosResponse.getObject(STREAMING_DATA);

                if (isNullOrEmpty(playerCaptionsTracklistRenderer)) {
                    playerCaptionsTracklistRenderer = iosResponse.getObject(CAPTIONS)
                            .getObject(PLAYER_CAPTIONS_TRACKLIST_RENDERER);
                }

                if (iosPoTokenResult != null) {
                    iosStreamingUrlsPoToken = iosPoTokenResult.streamingDataPoToken;
                }
            }
        } catch (final Exception ignored) {
            // Ignore exceptions related to IOS client fetch or parsing, as it is not
            // compulsory to play contents
        }
    }

    /**
     * Checks whether a player response is invalid.
     *
     * <p>
     * If YouTube detects that requests come from a third party client, they may replace the real
     * player response by another one of a video saying that this content is not available on this
     * app and to watch it on the latest version of YouTube. This behavior has been observed on the
     * {@code ANDROID} client, see
     * <a href="https://github.com/TeamNewPipe/NewPipe/issues/8713">
     *     https://github.com/TeamNewPipe/NewPipe/issues/8713</a>.
     * </p>
     *
     * <p>
     * YouTube may also sometimes for currently unknown reasons rate-limit an IP, and replace the
     * real one by a player response with a video that says that the requested video is
     * unavailable. This behaviour has been observed in Piped on the InnerTube clients used by the
     * extractor ({@code ANDROID} and {@code WEB} clients) which should apply for all clients, see
     * <a href="https://github.com/TeamPiped/Piped/issues/2487">
     *     https://github.com/TeamPiped/Piped/issues/2487</a>.
     * </p>
     *
     * <p>
     * We can detect this by checking whether the video ID of the player response returned is the
     * same as the one requested by the extractor.
     * </p>
     *
     * @param playerResponse a player response from any client
     * @param videoId        the video ID of the content requested
     * @return whether the video ID of the player response is not equal to the one requested
     */
    private static boolean isPlayerResponseNotValid(
            @Nonnull final JsonObject playerResponse,
            @Nonnull final String videoId) {
        return !videoId.equals(playerResponse.getObject("videoDetails")
                .getString("videoId"));
    }

    private static boolean isVideoAgeRestricted(@Nonnull final JsonObject playabilityStatus) {
        // This is language dependent
        return "login_required".equalsIgnoreCase(playabilityStatus.getString("status"))
                && playabilityStatus.getString("reason", "")
                .contains("age");
    }

    private static boolean isReloadPlayabilityStatus(@Nonnull final JsonObject playabilityStatus) {
        String reason = playabilityStatus.getString("reason", "");
        if (isNullOrEmpty(reason)) {
            final JsonArray messages = playabilityStatus.getArray("messages");
            if (messages != null && !messages.isEmpty()) {
                reason = messages.getString(0);
            }
        }

        if (isNullOrEmpty(reason)) {
            return false;
        }

        return isReloadErrorMessage(reason);
    }

    private static boolean isReloadErrorMessage(@Nullable final String message) {
        if (isNullOrEmpty(message)) {
            return false;
        }

        final String reasonLower = message.toLowerCase(Locale.ROOT);
        return reasonLower.contains("page needs to be reloaded")
                || reasonLower.contains("reload");
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    @Nonnull
    private JsonObject getVideoPrimaryInfoRenderer() {
        if (videoPrimaryInfoRenderer != null) {
            return videoPrimaryInfoRenderer;
        }

        videoPrimaryInfoRenderer = getVideoInfoRenderer("videoPrimaryInfoRenderer");
        return videoPrimaryInfoRenderer;
    }

    @Nonnull
    private JsonObject getVideoSecondaryInfoRenderer() {
        if (videoSecondaryInfoRenderer != null) {
            return videoSecondaryInfoRenderer;
        }

        videoSecondaryInfoRenderer = getVideoInfoRenderer("videoSecondaryInfoRenderer");
        return videoSecondaryInfoRenderer;
    }

    @Nonnull
    private JsonObject getVideoInfoRenderer(@Nonnull final String videoRendererName) {
        return nextResponse.getObject("contents")
                .getObject("twoColumnWatchNextResults")
                .getObject("results")
                .getObject("results")
                .getArray("contents")
                .stream()
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .filter(content -> content.has(videoRendererName))
                .map(content -> content.getObject(videoRendererName))
                .findFirst()
                .orElse(new JsonObject());
    }

    @Nonnull
    private <T extends Stream> List<T> getItags(
            final String streamingDataKey,
            final ItagItem.ItagType itagTypeWanted,
            final java.util.function.Function<ItagInfo, T> streamBuilderHelper,
            final String streamTypeExceptionMessage) throws ParsingException {
        try {
            final String videoId = getId();
            final List<T> streamList = new ArrayList<>();

            ytLog("getItags.entry type=" + streamTypeExceptionMessage
                    + " key=" + streamingDataKey
                    + " visionOs=" + streamingDataDiag(visionOsStreamingData, streamingDataKey)
                    + " android=" + streamingDataDiag(androidStreamingData, streamingDataKey)
                    + " html5=" + streamingDataDiag(html5StreamingData, streamingDataKey)
                    + " ios=" + streamingDataDiag(iosStreamingData, streamingDataKey));

            /*
            Use visionOsStreamingData first as the primary tokenless streaming source.

            The androidStreamingData is used as a fallback (requires poToken).

            The html5StreamingData comes from WEB_EMBEDDED_PLAYER or the TVHTML5 fallback.

            As iOS streaming data is affected by poTokens and not passing them should lead
            to 403 responses, it should be used as the last resort.

            NOTE: this used to be a Stream.of(...).flatMap(...).map(...).forEachOrdered(...)
            pipeline, but the lazy java.util.stream evaluation silently dropped every
            adaptive stream (the inner flatMap stream's elements never reached the terminal
            collector, so audio/video-only lists came back empty -> "degraded" 360p only).
            Replaced with explicit iteration, which is also much easier to follow.
            */
            final List<Pair<JsonObject, Pair<String, String>>> clientStreamingData =
                    java.util.Arrays.asList(
                            new Pair<>(visionOsStreamingData,
                                    new Pair<>(visionOsCpn, (String) null)),
                            new Pair<>(androidStreamingData,
                                    new Pair<>(androidCpn, androidStreamingUrlsPoToken)),
                            new Pair<>(html5StreamingData,
                                    new Pair<>(html5Cpn, html5StreamingUrlsPoToken)),
                            new Pair<>(iosStreamingData,
                                    new Pair<>(iosCpn, iosStreamingUrlsPoToken)));

            for (final Pair<JsonObject, Pair<String, String>> pair : clientStreamingData) {
                final List<ItagInfo> itagInfos = getStreamsFromStreamingDataKey(
                        videoId,
                        pair.getFirst(),
                        streamingDataKey,
                        itagTypeWanted,
                        pair.getSecond().getFirst(),
                        pair.getSecond().getSecond());
                for (final ItagInfo itagInfo : itagInfos) {
                    final T stream = streamBuilderHelper.apply(itagInfo);
                    if (!Stream.containSimilarStream(stream, streamList)) {
                        streamList.add(stream);
                    }
                }
            }

            ytLog("getItags.success type=" + streamTypeExceptionMessage
                    + " count=" + streamList.size());
            return streamList;
        } catch (final Exception e) {
            ytLog("getItags.FAILED type=" + streamTypeExceptionMessage
                    + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
            throw new ParsingException(
                    "Could not get " + streamTypeExceptionMessage + " streams", e);
        }
    }

    /**
     * Get the stream builder helper which will be used to build {@link AudioStream}s in
     * {@link #getItags(String, ItagItem.ItagType, java.util.function.Function, String)}
     *
     * <p>
     * The {@code StreamBuilderHelper} will set the following attributes in the
     * {@link AudioStream}s built:
     * <ul>
     *     <li>the {@link ItagItem}'s id of the stream as its id;</li>
     *     <li>{@link ItagInfo#getContent()} and {@link ItagInfo#getIsUrl()} as its content and
     *     as the value of {@code isUrl};</li>
     *     <li>the media format returned by the {@link ItagItem} as its media format;</li>
     *     <li>its average bitrate with the value returned by {@link
     *     ItagItem#getAverageBitrate()};</li>
     *     <li>the {@link ItagItem};</li>
     *     <li>the {@link DeliveryMethod#DASH DASH delivery method}, for OTF streams, live streams
     *     and ended streams.</li>
     * </ul>
     * </p>
     *
     * <p>
     * Note that the {@link ItagItem} comes from an {@link ItagInfo} instance.
     * </p>
     *
     * @return a stream builder helper to build {@link AudioStream}s
     */
    @Nonnull
    private java.util.function.Function<ItagInfo, AudioStream> getAudioStreamBuilderHelper() {
        return (itagInfo) -> {
            final ItagItem itagItem = itagInfo.getItagItem();
            final AudioStream.Builder builder = new AudioStream.Builder()
                    .setId(String.valueOf(itagItem.id))
                    .setContent(itagInfo.getContent(), itagInfo.getIsUrl())
                    .setMediaFormat(itagItem.getMediaFormat())
                    .setAverageBitrate(itagItem.getAverageBitrate())
                    .setAudioTrackId(itagItem.getAudioTrackId())
                    .setAudioTrackName(itagItem.getAudioTrackName())
                    .setAudioLocale(itagItem.getAudioLocale())
                    .setAudioTrackType(itagItem.getAudioTrackType())
                    .setItagItem(itagItem);

            if (streamType == StreamType.LIVE_STREAM
                    || streamType == StreamType.POST_LIVE_STREAM
                    || !itagInfo.getIsUrl()) {
                // For YouTube videos on OTF streams and for all streams of post-live streams
                // and live streams, only the DASH delivery method can be used.
                builder.setDeliveryMethod(DeliveryMethod.DASH);
            }

            return builder.build();
        };
    }

    /**
     * Get the stream builder helper which will be used to build {@link VideoStream}s in
     * {@link #getItags(String, ItagItem.ItagType, java.util.function.Function, String)}
     *
     * <p>
     * The {@code StreamBuilderHelper} will set the following attributes in the
     * {@link VideoStream}s built:
     * <ul>
     *     <li>the {@link ItagItem}'s id of the stream as its id;</li>
     *     <li>{@link ItagInfo#getContent()} and {@link ItagInfo#getIsUrl()} as its content and
     *     as the value of {@code isUrl};</li>
     *     <li>the media format returned by the {@link ItagItem} as its media format;</li>
     *     <li>whether it is video-only with the {@code areStreamsVideoOnly} parameter</li>
     *     <li>the {@link ItagItem};</li>
     *     <li>the resolution, by trying to use, in this order:
     *         <ol>
     *             <li>the height returned by the {@link ItagItem} + {@code p} + the frame rate if
     *             it is more than 30;</li>
     *             <li>the default resolution string from the {@link ItagItem};</li>
     *             <li>an empty string.</li>
     *         </ol>
     *     </li>
     *     <li>the {@link DeliveryMethod#DASH DASH delivery method}, for OTF streams, live streams
     *     and ended streams.</li>
     * </ul>
     *
     * <p>
     * Note that the {@link ItagItem} comes from an {@link ItagInfo} instance.
     * </p>
     *
     * @param areStreamsVideoOnly whether the stream builder helper will set the video
     *                            streams as video-only streams
     * @return a stream builder helper to build {@link VideoStream}s
     */
    @Nonnull
    private java.util.function.Function<ItagInfo, VideoStream> getVideoStreamBuilderHelper(
            final boolean areStreamsVideoOnly) {
        return (itagInfo) -> {
            final ItagItem itagItem = itagInfo.getItagItem();
            final VideoStream.Builder builder = new VideoStream.Builder()
                    .setId(String.valueOf(itagItem.id))
                    .setContent(itagInfo.getContent(), itagInfo.getIsUrl())
                    .setMediaFormat(itagItem.getMediaFormat())
                    .setIsVideoOnly(areStreamsVideoOnly)
                    .setItagItem(itagItem);

            final String resolutionString = itagItem.getResolutionString();
            builder.setResolution(resolutionString != null ? resolutionString
                    : "");

            if (streamType != StreamType.VIDEO_STREAM || !itagInfo.getIsUrl()) {
                // For YouTube videos on OTF streams and for all streams of post-live streams
                // and live streams, only the DASH delivery method can be used.
                builder.setDeliveryMethod(DeliveryMethod.DASH);
            }

            return builder.build();
        };
    }

    @Nonnull
    private List<ItagInfo> getStreamsFromStreamingDataKey(
            final String videoId,
            final JsonObject streamingData,
            final String streamingDataKey,
            @Nonnull final ItagItem.ItagType itagTypeWanted,
            @Nonnull final String contentPlaybackNonce,
            @Nullable final String poToken) {
        final List<ItagInfo> result = new ArrayList<>();
        if (streamingData == null || !streamingData.has(streamingDataKey)) {
            return result;
        }

        for (final Object entry : streamingData.getArray(streamingDataKey)) {
            if (!(entry instanceof JsonObject)) {
                continue;
            }
            final JsonObject formatData = (JsonObject) entry;
            final int rawItag = formatData.getInt("itag");
            try {
                final ItagItem itagItem = ItagItem.getItag(rawItag);
                if (itagItem.itagType == itagTypeWanted) {
                    final ItagInfo info = buildAndAddItagInfoToList(videoId, formatData,
                            itagItem, itagItem.itagType, contentPlaybackNonce, poToken);
                    if (info == null) {
                        // buildAndAddItagInfoToList returns null when the format has neither a
                        // direct "url" nor a cipher/signatureCipher to build a stream URL from.
                        ytLog("getStreams.buildNull key=" + streamingDataKey
                                + " type=" + itagTypeWanted + " itag=" + rawItag
                                + " cpn=" + contentPlaybackNonce
                                + " hasPot=" + (poToken != null)
                                + " keys=" + formatData.keySet());
                        continue;
                    }
                    ytLog("getStreams.kept key=" + streamingDataKey
                            + " type=" + itagTypeWanted + " itag=" + rawItag
                            + " cpn=" + contentPlaybackNonce
                            + " hasPot=" + (poToken != null));
                    result.add(info);
                }
            } catch (final ExtractionException e) {
                // If the itag is not supported, the n parameter of HTML5 clients cannot be
                // decoded or buildAndAddItagInfoToList fails, we end up here.
                ytLog("getStreams.dropped key=" + streamingDataKey
                        + " type=" + itagTypeWanted + " itag=" + rawItag
                        + " cpn=" + contentPlaybackNonce
                        + " hasPot=" + (poToken != null)
                        + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        return result;
    }

    private ItagInfo buildAndAddItagInfoToList(
            @Nonnull final String videoId,
            @Nonnull final JsonObject formatData,
            @Nonnull final ItagItem itagItem,
            @Nonnull final ItagItem.ItagType itagType,
            @Nonnull final String contentPlaybackNonce,
            @Nullable final String poToken) throws ExtractionException {
        String streamUrl;
        if (formatData.has("url")) {
            streamUrl = formatData.getString("url");
        } else {
            // This url has an obfuscated signature
            final String cipherString = formatData.getString(CIPHER,
                    formatData.getString(SIGNATURE_CIPHER));

            if (isNullOrEmpty(cipherString)) {
                return null;
            }

            final var cipher = Parser.compatParseMap(cipherString);
            try {
                final String signature = YoutubeJavaScriptPlayerManager.deobfuscateSignature(
                        videoId, cipher.getOrDefault("s", ""));
                streamUrl = cipher.get("url") + "&" + cipher.get("sp") + "=" + signature;
            } catch (final ExtractionException e) {
                ytLog("deobfuscateSignature.failed itag=" + itagItem.id
                        + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
                throw e;
            }
        }

        // Decode the n parameter if it is present
        // If it cannot be decoded, the stream cannot be used as streaming URLs return HTTP 403
        // responses if it has not the right value
        // Exceptions thrown by
        // YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated are so
        // propagated to the parent which ignores streams in this case
        try {
            streamUrl = YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(
                    videoId, streamUrl);
        } catch (final ExtractionException e) {
            ytLog("nParamDeobfuscation.failed itag=" + itagItem.id
                    + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
            throw e;
        }

        // Add the content playback nonce to the stream URL
        streamUrl += "&" + CPN + "=" + contentPlaybackNonce;

        // Add the poToken, if there is one
        if (poToken != null) {
            streamUrl += "&pot=" + poToken;
        }

        final JsonObject initRange = formatData.getObject("initRange");
        final JsonObject indexRange = formatData.getObject("indexRange");
        final String mimeType = formatData.getString("mimeType", "");
        final String codec = mimeType.contains("codecs")
                ? mimeType.split("\"")[1] : "";

        itagItem.setBitrate(formatData.getInt("bitrate"));
        itagItem.setWidth(formatData.getInt("width"));
        itagItem.setHeight(formatData.getInt("height"));
        itagItem.setInitStart(Integer.parseInt(initRange.getString("start", "-1")));
        itagItem.setInitEnd(Integer.parseInt(initRange.getString("end", "-1")));
        itagItem.setIndexStart(Integer.parseInt(indexRange.getString("start", "-1")));
        itagItem.setIndexEnd(Integer.parseInt(indexRange.getString("end", "-1")));
        itagItem.setQuality(formatData.getString("quality"));
        itagItem.setCodec(codec);
        itagItem.setIsDrc(formatData.getBoolean("isDrc", false));
        itagItem.setLastModified(Long.parseLong(formatData.getString("lastModified", "-1")));
        itagItem.setXtags(formatData.getString("xtags"));

        if (streamType == StreamType.LIVE_STREAM || streamType == StreamType.POST_LIVE_STREAM) {
            itagItem.setTargetDurationSec(formatData.getInt("targetDurationSec"));
        }

        if (itagType == ItagItem.ItagType.VIDEO || itagType == ItagItem.ItagType.VIDEO_ONLY) {
            itagItem.setFps(formatData.getInt("fps"));
        } else if (itagType == ItagItem.ItagType.AUDIO) {
            // YouTube return the audio sample rate as a string
            itagItem.setSampleRate(Integer.parseInt(formatData.getString("audioSampleRate")));
            itagItem.setAudioChannels(formatData.getInt("audioChannels",
                    // Most audio streams have two audio channels, so use this value if the real
                    // count cannot be extracted
                    // Doing this prevents an exception when generating the
                    // AudioChannelConfiguration element of DASH manifests of audio streams in
                    // YoutubeDashManifestCreatorUtils
                    2));

            final String audioTrackId = formatData.getObject("audioTrack")
                    .getString("id");
            if (!isNullOrEmpty(audioTrackId)) {
                itagItem.setAudioTrackId(audioTrackId);
                final int audioTrackIdLastLocaleCharacter = audioTrackId.indexOf(".");
                if (audioTrackIdLastLocaleCharacter != -1) {
                    // Audio tracks IDs are in the form LANGUAGE_CODE.TRACK_NUMBER
                    LocaleCompat.forLanguageTag(
                            audioTrackId.substring(0, audioTrackIdLastLocaleCharacter)
                    ).ifPresent(itagItem::setAudioLocale);
                }
                itagItem.setAudioTrackType(YoutubeParsingHelper.extractAudioTrackType(streamUrl));
            }

            itagItem.setAudioTrackName(formatData.getObject("audioTrack")
                    .getString("displayName"));
        }

        // YouTube return the content length and the approximate duration as strings
        itagItem.setContentLength(Long.parseLong(formatData.getString("contentLength",
                String.valueOf(CONTENT_LENGTH_UNKNOWN))));
        itagItem.setApproxDurationMs(Long.parseLong(formatData.getString("approxDurationMs",
                String.valueOf(APPROX_DURATION_MS_UNKNOWN))));

        final ItagInfo itagInfo = new ItagInfo(streamUrl, itagItem);

        if (streamType == StreamType.VIDEO_STREAM) {
            itagInfo.setIsUrl(!formatData.getString("type", "")
                    .equalsIgnoreCase("FORMAT_STREAM_TYPE_OTF"));
        } else {
            // We are currently not able to generate DASH manifests for running
            // livestreams, so because of the requirements of StreamInfo
            // objects, return these streams as DASH URL streams (even if they
            // are not playable).
            // Ended livestreams are returned as non URL streams
            itagInfo.setIsUrl(streamType != StreamType.POST_LIVE_STREAM);
        }

        return itagInfo;
    }


    /**
     * {@inheritDoc}
     * Should return a list of Frameset object that contains preview of stream frames
     *
     * <p><b>Warning:</b> When using this method be aware
     * that the YouTube API very rarely returns framesets,
     * that are slightly too small e.g. framesPerPageX = 5, frameWidth = 160, but the url contains
     * a storyboard that is only 795 pixels wide (5*160 &gt; 795). You will need to handle this
     * "manually" to avoid errors.</p>
     *
     * @see <a href="https://github.com/TeamNewPipe/NewPipe/pull/11596">
     *     TeamNewPipe/NewPipe#11596</a>
     */
    @Nonnull
    @Override
    public List<Frameset> getFrames() throws ExtractionException {
        try {
            final String storyboardsRendererSpec = getStoryboardsRendererSpec();
            if (storyboardsRendererSpec == null) {
                return Collections.emptyList();
            }

            final String[] spec = storyboardsRendererSpec.split("\\|");
            final String url = spec[0];
            final List<Frameset> result = new ArrayList<>(spec.length - 1);

            for (int i = 1; i < spec.length; ++i) {
                final String[] parts = spec[i].split("#");
                if (parts.length != 8 || Integer.parseInt(parts[5]) == 0) {
                    continue;
                }
                final int totalCount = Integer.parseInt(parts[2]);
                final int framesPerPageX = Integer.parseInt(parts[3]);
                final int framesPerPageY = Integer.parseInt(parts[4]);
                final String baseUrl = url.replace("$L", String.valueOf(i - 1))
                        .replace("$N", parts[6]) + "&sigh=" + parts[7];
                final List<String> urls;
                if (baseUrl.contains("$M")) {
                    final int totalPages = (int) Math.ceil(totalCount / (double)
                            (framesPerPageX * framesPerPageY));
                    urls = new ArrayList<>(totalPages);
                    for (int j = 0; j < totalPages; j++) {
                        urls.add(baseUrl.replace("$M", String.valueOf(j)));
                    }
                } else {
                    urls = Collections.singletonList(baseUrl);
                }
                result.add(new Frameset(
                        urls,
                        /*frameWidth=*/Integer.parseInt(parts[0]),
                        /*frameHeight=*/Integer.parseInt(parts[1]),
                        totalCount,
                        /*durationPerFrame=*/Integer.parseInt(parts[5]),
                        framesPerPageX,
                        framesPerPageY
                ));
            }
            return result;
        } catch (final Exception e) {
            throw new ExtractionException("Could not get frames", e);
        }
    }

    @Nullable
    private String getStoryboardsRendererSpec() {
        // The WEB metadata response (playerResponse) is requested with
        // "&$fields=microformat,videoDetails" for speed, so it no longer carries "storyboards".
        // VISIONOS is the primary streaming client now and its response is a *full* player
        // response, so it is the reliable storyboard source. Check it (and the other full mobile
        // responses) before falling back to the metadata WEB response. Without this the seekbar
        // preview thumbnails are empty (getFrames() returns nothing). See OPTIMIZATIONS.md.
        // Diagnostic that pinned down the empty-seekbar-preview bug (commented out to avoid noise,
        // kept for future use — re-enable to see which client responses carry "storyboards"):
        // ytLog("storyboards.sources"
        //         + " web=" + hasStoryboards(playerResponse)
        //         + " androidVr=" + hasStoryboards(androidVrPlayerResponse)
        //         + " android=" + hasStoryboards(androidPlayerResponse)
        //         + " ios=" + hasStoryboards(iosPlayerResponse));
        String spec = getStoryboardsRendererSpecFrom(visionOsPlayerResponse);
        if (spec != null) {
            return spec;
        }
        spec = getStoryboardsRendererSpecFrom(playerResponse);
        if (spec != null) {
            return spec;
        }
        spec = getStoryboardsRendererSpecFrom(androidPlayerResponse);
        if (spec != null) {
            return spec;
        }
        return getStoryboardsRendererSpecFrom(iosPlayerResponse);
    }

    private static boolean hasStoryboards(@Nullable final JsonObject response) {
        return response != null && response.has("storyboards");
    }

    @Nullable
    private static String getStoryboardsRendererSpecFrom(@Nullable final JsonObject response) {
        if (response == null || !response.has("storyboards")) {
            return null;
        }

        final JsonObject storyboards = response.getObject("storyboards");
        if (storyboards == null) {
            return null;
        }

        final JsonObject storyboardsRenderer = storyboards.getObject(
                storyboards.has("playerLiveStoryboardSpecRenderer")
                        ? "playerLiveStoryboardSpecRenderer"
                        : "playerStoryboardSpecRenderer"
        );

        if (storyboardsRenderer == null) {
            return null;
        }

        return storyboardsRenderer.getString("spec");
    }

    @Nonnull
    @Override
    public Privacy getPrivacy() {
        return playerMicroFormatRenderer.getBoolean("isUnlisted")
                ? Privacy.UNLISTED
                : Privacy.PUBLIC;
    }

    @Nonnull
    @Override
    public String getCategory() {
        return playerMicroFormatRenderer.getString("category", "");
    }

    @Nonnull
    @Override
    public String getLicence() throws ParsingException {
        final JsonObject metadataRowRenderer = getVideoSecondaryInfoRenderer()
                .getObject("metadataRowContainer")
                .getObject("metadataRowContainerRenderer")
                .getArray("rows")
                .getObject(0)
                .getObject("metadataRowRenderer");

        final JsonArray contents = metadataRowRenderer.getArray("contents");
        final String license = getTextFromObject(contents.getObject(0));
        return license != null
                && "Licence".equals(getTextFromObject(metadataRowRenderer.getObject("title")))
                ? license
                : "YouTube licence";
    }

    @Override
    public Locale getLanguageInfo() {
        return null;
    }

    @Nonnull
    @Override
    public List<String> getTags() {
        return JsonUtils.getStringListFromJsonArray(playerResponse.getObject("videoDetails")
                .getArray("keywords"));
    }

    @Nonnull
    @Override
    public List<StreamSegment> getStreamSegments() throws ParsingException {

        if (!nextResponse.has("engagementPanels")) {
            return Collections.emptyList();
        }

        final JsonArray segmentsArray = nextResponse.getArray("engagementPanels")
                .stream()
                // Check if object is a JsonObject
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                // Check if the panel is the correct one
                .filter(panel -> "engagement-panel-macro-markers-description-chapters".equals(
                        panel
                                .getObject("engagementPanelSectionListRenderer")
                                .getString("panelIdentifier")))
                // Extract the data
                .map(panel -> panel
                        .getObject("engagementPanelSectionListRenderer")
                        .getObject("content")
                        .getObject("macroMarkersListRenderer")
                        .getArray("contents"))
                .findFirst()
                .orElse(null);

        // If no data was found exit
        if (segmentsArray == null) {
            return Collections.emptyList();
        }

        final long duration = getLength();
        final List<StreamSegment> segments = new ArrayList<>();
        for (final JsonObject segmentJson : segmentsArray.stream()
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .map(object -> object.getObject("macroMarkersListItemRenderer"))
                .collect(Collectors.toList())
        ) {
            final int startTimeSeconds = segmentJson.getObject("onTap")
                    .getObject("watchEndpoint").getInt("startTimeSeconds", -1);

            if (startTimeSeconds == -1) {
                throw new ParsingException("Could not get stream segment start time.");
            }
            if (startTimeSeconds > duration) {
                break;
            }

            final String title = getTextFromObject(segmentJson.getObject("title"));
            if (isNullOrEmpty(title)) {
                throw new ParsingException("Could not get stream segment title.");
            }

            final StreamSegment segment = new StreamSegment(title, startTimeSeconds);
            segment.setUrl(getUrl() + "?t=" + startTimeSeconds);
            if (segmentJson.has("thumbnail")) {
                final JsonArray previewsArray = segmentJson
                        .getObject("thumbnail")
                        .getArray("thumbnails");
                if (!previewsArray.isEmpty()) {
                    // Assume that the thumbnail with the highest resolution is at the last position
                    final String url = previewsArray
                            .getObject(previewsArray.size() - 1)
                            .getString("url");
                    segment.setPreviewUrl(fixThumbnailUrl(url));
                }
            }
            segments.add(segment);
        }
        return segments;
    }

    @Nonnull
    @Override
    public List<MetaInfo> getMetaInfo() throws ParsingException {
        return YoutubeMetaInfoHelper.getMetaInfo(nextResponse
                .getObject("contents")
                .getObject("twoColumnWatchNextResults")
                .getObject("results")
                .getObject("results")
                .getArray("contents"));
    }

    /**
     * Set the {@link PoTokenProvider} instance to be used for fetching {@code poToken}s.
     *
     * <p>
     * This method allows setting an implementation of {@link PoTokenProvider} which will be used
     * to obtain poTokens required for YouTube player requests and streaming URLs. These tokens
     * are used by YouTube to verify the integrity of the user's device or browser and are required
     * for playback with several clients.
     * </p>
     *
     * <p>
     * Without a {@link PoTokenProvider}, the extractor makes its best effort to fetch as many
     * streams as possible, but without {@code poToken}s, some formats may be not available or
     * fetching may be slower due to additional requests done to get streams.
     * </p>
     *
     * <p>
     * Note that any provider change will be only applied on the next {@link #fetchPage()} request.
     * </p>
     *
     * @param poTokenProvider the {@link PoTokenProvider} instance to set, which can be null to
     *                        remove a provider already passed
     * @see PoTokenProvider
     */
    @SuppressWarnings("unused")
    public static void setPoTokenProvider(@Nullable final PoTokenProvider poTokenProvider) {
        YoutubeStreamExtractor.poTokenProvider = poTokenProvider;
    }

    /**
     * Set whether to fetch the iOS player responses.
     *
     * <p>
     * This method allows fetching the iOS player response, which can be useful in scenarios where
     * streams from the iOS player response are needed, especially HLS manifests.
     * </p>
     *
     * <p>
     * Note that at the time of writing, YouTube is rolling out a {@code poToken} requirement on
     * this client, formats from HLS manifests do not seem to be affected.
     * </p>
     *
     * @param fetchIosClient whether to fetch the iOS client
     */
    @SuppressWarnings("unused")
    public static void setFetchIosClient(final boolean fetchIosClient) {
        YoutubeStreamExtractor.fetchIosClient = fetchIosClient;
    }
}
