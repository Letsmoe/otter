<script lang="ts">
	// Desktop player: fullscreen (or inline) video with a hover-driven control
	// bar, keyboard shortcuts, scrub preview, speed, audio/caption/voice-boost
	// panel, sources, episodes with next-episode and an end screen, plus
	// resume, rating and Watch Together sync, chat and reactions.
	//
	// Shortcuts: Space/K play, J/L and arrows ±10s, Up/Down volume, M mute,
	// F fullscreen, C captions, N next episode, < > speed, 0-9 jump, Esc close.
	import { onMount, untrack } from 'svelte';
	import { fade, scale } from 'svelte/transition';
	import { backOut } from 'svelte/easing';
	import { get } from 'svelte/store';
	import type Hls from 'hls.js';
	import XIcon from 'phosphor-svelte/lib/XIcon';
	import PlayIcon from 'phosphor-svelte/lib/PlayIcon';
	import PauseIcon from 'phosphor-svelte/lib/PauseIcon';
	import SpeakerHighIcon from 'phosphor-svelte/lib/SpeakerHighIcon';
	import SpeakerLowIcon from 'phosphor-svelte/lib/SpeakerLowIcon';
	import SpeakerXIcon from 'phosphor-svelte/lib/SpeakerXIcon';
	import ArrowsOutIcon from 'phosphor-svelte/lib/ArrowsOutIcon';
	import ArrowsInIcon from 'phosphor-svelte/lib/ArrowsInIcon';
	import ArrowCounterClockwiseIcon from 'phosphor-svelte/lib/ArrowCounterClockwiseIcon';
	import ArrowClockwiseIcon from 'phosphor-svelte/lib/ArrowClockwiseIcon';
	import GaugeIcon from 'phosphor-svelte/lib/GaugeIcon';
	import StackIcon from 'phosphor-svelte/lib/StackIcon';
	import SkipForwardIcon from 'phosphor-svelte/lib/SkipForwardIcon';
	import SubtitlesIcon from 'phosphor-svelte/lib/SubtitlesIcon';
	import CardsThreeIcon from 'phosphor-svelte/lib/CardsThreeIcon';
	import UsersThreeIcon from 'phosphor-svelte/lib/UsersThreeIcon';
	import CheckIcon from 'phosphor-svelte/lib/CheckIcon';
	import { page } from '$app/state';
	import { activeProfile, type Profile } from '@letsmoe/otter-app/profile';
	import { fetchResumePosition, recordProgress } from '@letsmoe/otter-app/discovery';
	import {
		captionLanguageOf,
		captionPreferencesOf,
		defaultCaptionKey,
		embeddedTrackLabel,
		twoLetterLanguage,
		type CaptionTrack,
		type SubtitleSize
	} from '@letsmoe/otter-app/captions';
	import {
		fetchSubtitles,
		saveCaptionPreferences,
		subtitleFileUrl,
		type CaptionPreferenceChange,
		type Subtitle
	} from '@letsmoe/otter-app/subtitles';
	import {
		catchUpRate,
		expectedPosition,
		formatRoomCode,
		needsSeek,
		type SharedSource
	} from '@letsmoe/otter-app/together';
	import { captionStyleOf } from '@letsmoe/otter-app/captionStyle';
	import { createVoiceBoost, type VoiceBoost } from '$lib/voiceBoost';
	import { together, type RemotePlayback } from '$lib/components/together/together.svelte';
	import PeerAvatar from '$lib/components/together/PeerAvatar.svelte';
	import TogetherPanel from '$lib/components/together/TogetherPanel.svelte';
	import TogetherChat from '$lib/components/together/TogetherChat.svelte';
	import TogetherOverlay from '$lib/components/together/TogetherOverlay.svelte';
	import Scrubber from './player/Scrubber.svelte';
	import RatingTrio from './player/RatingTrio.svelte';
	import PlayerPanel from './player/PlayerPanel.svelte';
	import SourcesPanel, { type PlayerSource } from './player/SourcesPanel.svelte';
	import EpisodesPanel, { type PlayerEpisode } from './player/EpisodesPanel.svelte';
	import TracksPanel, { type AudioTrack } from './player/TracksPanel.svelte';
	import EndScreen from './player/EndScreen.svelte';
	import { formatTime } from './player/formatTime';
	import { shiftCues } from './player/captionOffset';

	const SKIP_SECONDS = 10;
	const CONTROLS_HIDE_MS = 3000;
	const SINGLE_CLICK_DELAY_MS = 220;
	const HINT_MS = 900;
	const VOLUME_STEP = 0.05;
	const SPEEDS = [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2];
	// Progress is saved at most this often while playing, plus on pause and close.
	const SAVE_INTERVAL_SECONDS = 15;
	// Watch Together: the host's position goes out this often.
	const HEARTBEAT_MS = 1000;
	// After a sync jump, heartbeats wait this long so the stream can settle.
	const SEEK_SETTLE_MS = 2500;
	// A catch-up rate ends on its own when heartbeats stop arriving.
	const CATCH_UP_TIMEOUT_MS = 2500;
	// After pressing a control, heartbeats that crossed it on the way are ignored.
	const LOCAL_ACTION_GRACE_MS = 2000;
	// Buffering shorter than this doesn't pause the others.
	const STALL_REPORT_MS = 800;

	type Panel = 'tracks' | 'sources' | 'episodes' | 'together' | null;

	interface Props {
		src: string;
		mimeType: string;
		title: string;
		/** movie:… or episode:…; enables resume, progress tracking, captions and rating. */
		mediaId?: string;
		// Inline players embed in the page (aspect-video box) instead of taking
		// over the viewport as a fullscreen modal.
		inline?: boolean;
		/** Other links for the title; switching keeps the playback position. */
		sources?: PlayerSource[];
		currentSourceId?: string;
		/** The playing link; Watch Together guests play the same one. */
		sharedSource?: SharedSource | null;
		onsource?: (sourceId: string) => void;
		/** Shows "Next Ep." and the end screen's Next Episode when set. */
		onnext?: () => void;
		/** A series' episodes; enables the Episodes panel. */
		episodes?: PlayerEpisode[];
		onepisode?: (episodeId: string) => void;
		/** Shown under the spinner while there is no src yet. */
		status?: string;
		/** A failure from finding or resolving a source, before playback. */
		loadError?: string | null;
		onclose: () => void;
	}

	let {
		src,
		mimeType,
		title,
		mediaId,
		inline = false,
		sources = [],
		currentSourceId,
		sharedSource = null,
		onsource,
		onnext,
		episodes = [],
		onepisode,
		status = 'Loading…',
		loadError = null,
		onclose
	}: Props = $props();

	let videoEl = $state<HTMLVideoElement | undefined>();
	let previewVideoEl = $state<HTMLVideoElement | undefined>();
	let containerEl = $state<HTMLDivElement | undefined>();
	let speedMenuEl = $state<HTMLDivElement | undefined>();

	let playing = $state(false);
	let buffering = $state(true);
	let ended = $state(false);
	let error = $state<string | null>(null);
	let currentTime = $state(0);
	let duration = $state(0);
	let bufferedEnd = $state(0);
	let volume = $state(1);
	let muted = $state(false);
	let speed = $state(1);
	let fullscreen = $state(false);
	let panel = $state<Panel>(null);
	let speedMenuOpen = $state(false);
	let controlsVisible = $state(true);
	let pointerOverControls = $state(false);
	let previewTime = $state<number | null>(null);
	// Brief centred bubble ("+10s", "Volume 70%") after a shortcut.
	let hint = $state<{ text: string; key: number } | null>(null);

	let hlsPlayer: Hls | null = null;
	let audioTracks = $state<AudioTrack[]>([]);
	let audioIndex = $state(0);

	let hideTimer: ReturnType<typeof setTimeout> | undefined;
	let hintTimer: ReturnType<typeof setTimeout> | undefined;
	let singleClickTimer: ReturnType<typeof setTimeout> | undefined;
	let lastSavedAt = 0;
	let resumeAt = 0;
	let lastPreviewSeek = 0;
	let localActionUntil = 0;
	let settlingUntil = 0;
	// Watch Together nudges the speed by a few percent to close small drift.
	let catchUpFactor = 1;
	let catchUpTimer: ReturnType<typeof setTimeout> | undefined;
	// Watch Together: whether the group wants playback running. The video stays
	// paused (holding) until everyone has loaded the title.
	let wantPlaying = $state(true);
	let waitingFor = $derived(together.holdingFor(mediaId));
	let holding = $derived(waitingFor.length > 0);
	let wasHolding = false;
	let togetherView = $state<'chat' | 'room'>('chat');
	let stateReportTimer: ReturnType<typeof setTimeout> | undefined;

	let remaining = $derived(Math.max(0, duration - currentTime));
	let shownError = $derived(loadError || error);
	let showSources = $derived(sources.length > 1 && onsource !== undefined);
	let showEpisodes = $derived(episodes.length > 0 && onepisode !== undefined);
	let previewPercent = $derived(percentOf(previewTime));

	function percentOf(seconds: number | null): number {
		if (seconds === null || !duration) return 0;
		return (seconds / duration) * 100;
	}

	function isHls(): boolean {
		return mimeType.includes('mpegURL') || src.includes('.m3u8');
	}

	function iconButtonClass(): string {
		return 'flex h-10 w-10 flex-none items-center justify-center rounded-full text-white/80 transition-colors hover:bg-white/15 hover:text-white';
	}

	function textButtonClass(active: boolean): string {
		const base =
			'flex h-9 items-center gap-2 rounded-full px-3 text-xs font-semibold transition-colors hover:bg-white/15';
		if (active) return `${base} bg-white/15 text-white`;
		return `${base} text-white/80 hover:text-white`;
	}

	// Controls ---------------------------------------------------------------

	function canHideControls(): boolean {
		if (!playing || panel !== null || speedMenuOpen) return false;
		return previewTime === null && !pointerOverControls;
	}

	function scheduleHide() {
		clearTimeout(hideTimer);
		hideTimer = setTimeout(() => {
			if (canHideControls()) controlsVisible = false;
		}, CONTROLS_HIDE_MS);
	}

	function showControls() {
		controlsVisible = true;
		scheduleHide();
	}

	function flashHint(text: string) {
		hint = { text, key: Date.now() };
		clearTimeout(hintTimer);
		hintTimer = setTimeout(() => (hint = null), HINT_MS);
	}

	function openPanel(next: Panel) {
		speedMenuOpen = false;
		panel = next;
		controlsVisible = true;
	}

	function closePanel() {
		panel = null;
		showControls();
	}

	function togglePanel(next: Panel) {
		if (panel === next) {
			closePanel();
			return;
		}
		openPanel(next);
	}

	function closeSpeedMenuOnOutsideClick(event: MouseEvent) {
		if (!speedMenuOpen) return;
		if (speedMenuEl?.contains(event.target as Node)) return;
		speedMenuOpen = false;
	}

	// Playback ------------------------------------------------------------------

	function announceLocalAction() {
		localActionUntil = Date.now() + LOCAL_ACTION_GRACE_MS;
		together.announcePlayback();
	}

	// While Watch Together holds, the video is paused but may be meant to play.
	function intendedPlaying(): boolean {
		if (holding || !videoEl) return wantPlaying;
		return !videoEl.paused;
	}

	function applyIntent() {
		if (!videoEl || !src) return;
		if (!wantPlaying || holding) {
			videoEl.pause();
			return;
		}
		if (videoEl.paused && !ended) videoEl.play().catch(() => {});
	}

	function togglePlay() {
		if (!videoEl) return;
		wantPlaying = !intendedPlaying();
		applyIntent();
		announceLocalAction();
		showControls();
	}

	function skip(seconds: number) {
		if (!videoEl) return;
		videoEl.currentTime = Math.min(duration, Math.max(0, videoEl.currentTime + seconds));
		announceLocalAction();
		showControls();
	}

	function skipWithHint(seconds: number) {
		skip(seconds);
		if (seconds < 0) flashHint(`−${Math.abs(seconds)}s`);
		else flashHint(`+${seconds}s`);
	}

	function seekTo(seconds: number) {
		if (!videoEl) return;
		videoEl.currentTime = seconds;
		announceLocalAction();
		showControls();
	}

	function replay() {
		ended = false;
		seekTo(0);
		wantPlaying = true;
		applyIntent();
	}

	function setVolume(value: number) {
		if (!videoEl) return;
		videoEl.volume = Math.min(1, Math.max(0, value));
		videoEl.muted = false;
	}

	function syncVolumeState() {
		if (!videoEl) return;
		volume = videoEl.volume;
		muted = videoEl.muted;
	}

	function onVolumeInput(event: Event) {
		setVolume(Number((event.target as HTMLInputElement).value));
	}

	function adjustVolume(delta: number) {
		if (!videoEl) return;
		setVolume(videoEl.volume + delta);
		flashHint(`Volume ${Math.round(videoEl.volume * 100)}%`);
	}

	function toggleMute() {
		if (!videoEl) return;
		videoEl.muted = !videoEl.muted;
		if (videoEl.muted) flashHint('Muted');
	}

	async function toggleFullscreen() {
		if (!containerEl) return;
		if (document.fullscreenElement) {
			await document.exitFullscreen();
			return;
		}
		await containerEl.requestFullscreen();
	}

	function chooseSpeed(value: number) {
		speed = value;
		speedMenuOpen = false;
		if (videoEl) videoEl.playbackRate = value * catchUpFactor;
		flashHint(`${value}x`);
	}

	function stepSpeed(direction: 1 | -1) {
		const index = SPEEDS.indexOf(speed);
		const next = SPEEDS[index + direction];
		if (next === undefined) return;
		chooseSpeed(next);
	}

	function jumpToTenth(digit: number) {
		if (!duration) return;
		seekTo((duration * digit) / 10);
	}

	function chooseSource(sourceId: string) {
		panel = null;
		if (sourceId === currentSourceId) return;
		// Continue the new link where the old one was.
		resumeAt = videoEl?.currentTime || 0;
		onsource?.(sourceId);
	}

	function chooseEpisode(episodeId: string) {
		panel = null;
		if (episodeId === mediaId) return;
		saveProgress(true);
		onepisode?.(episodeId);
	}

	function playNext() {
		if (!onnext) return;
		saveProgress(true);
		onnext();
	}

	// A single click toggles play; a double click goes fullscreen instead.
	function onSurfaceClick() {
		clearTimeout(singleClickTimer);
		singleClickTimer = setTimeout(togglePlay, SINGLE_CLICK_DELAY_MS);
	}

	function onSurfaceDoubleClick() {
		clearTimeout(singleClickTimer);
		toggleFullscreen();
	}

	// Hovering or dragging the scrubber shows the time and, for direct files, that frame.
	function onPreview(seconds: number | null) {
		previewTime = seconds;
		if (seconds === null) return;
		const now = Date.now();
		if (!previewVideoEl || now - lastPreviewSeek < 120) return;
		lastPreviewSeek = now;
		previewVideoEl.currentTime = seconds;
	}

	// Progress ---------------------------------------------------------------

	function saveProgress(force = false) {
		const profile = get(activeProfile);
		if (!mediaId || !videoEl || !profile) return;
		const total = videoEl.duration;
		// Progress needs a known duration (live streams have none).
		if (!isFinite(total) || total <= 0) return;
		if (!force && Math.abs(videoEl.currentTime - lastSavedAt) < SAVE_INTERVAL_SECONDS) return;
		lastSavedAt = videoEl.currentTime;
		recordProgress({
			profileId: profile.id,
			mediaId,
			progressSeconds: videoEl.currentTime,
			durationSeconds: total
		});
	}

	function onLoadedMetadata() {
		if (!videoEl) return;
		duration = videoEl.duration || 0;
		videoEl.playbackRate = speed * catchUpFactor;
		if (resumeAt > 0 && resumeAt < duration) videoEl.currentTime = resumeAt;
	}

	function onTimeUpdate() {
		if (!videoEl) return;
		currentTime = videoEl.currentTime;
		const ranges = videoEl.buffered;
		if (ranges.length > 0) bufferedEnd = ranges.end(ranges.length - 1);
		saveProgress();
	}

	function onEnded() {
		saveProgress(true);
		ended = true;
		controlsVisible = false;
	}

	function close() {
		saveProgress(true);
		onclose();
	}

	// Captions ------------------------------------------------------------------

	let preferences = $derived(captionPreferencesOf($activeProfile));
	let profileId = $derived(idOf($activeProfile));
	let captionStyle = $derived(captionStyleOf($activeProfile));

	function idOf(profile: Profile | null): string | null {
		if (!profile) return null;
		return profile.id;
	}

	let externalSubtitles = $state<Subtitle[]>([]);
	let embeddedTracks = $state<CaptionTrack[]>([]);
	let selectedCaptionKey = $state<string | null>(null);
	let captionOffsetSeconds = $state(0);
	// Set once the viewer picks a track or Off; the profile default stops applying.
	let captionChosenByUser = false;

	function externalTrackOf(subtitle: Subtitle): CaptionTrack {
		return {
			key: `external:${subtitle.id}`,
			kind: 'external',
			language: subtitle.language,
			label: subtitle.label,
			detail: subtitle.release
		};
	}

	let captionTracks = $derived<CaptionTrack[]>([
		...externalSubtitles.map(externalTrackOf),
		...embeddedTracks
	]);

	function showExternalTrack(element: HTMLVideoElement, key: string | null) {
		const externalIds = new Set(externalSubtitles.map((subtitle) => subtitle.id));
		for (const textTrack of Array.from(element.textTracks)) {
			if (!externalIds.has(textTrack.id)) continue;
			textTrack.mode = 'disabled';
			if (key === `external:${textTrack.id}`) textTrack.mode = 'showing';
		}
	}

	function showEmbeddedTrack(player: Hls, key: string | null) {
		if (key === null || !key.startsWith('embedded:')) {
			player.subtitleDisplay = false;
			return;
		}
		player.subtitleTrack = Number(key.slice('embedded:'.length));
		player.subtitleDisplay = true;
	}

	function applyCaptionSelection(element: HTMLVideoElement, key: string | null) {
		showExternalTrack(element, key);
		if (hlsPlayer) showEmbeddedTrack(hlsPlayer, key);
	}

	// Cues of a file load after the track shows, so this runs on load as well.
	function applyCaptionOffset() {
		if (!videoEl) return;
		for (const textTrack of Array.from(videoEl.textTracks)) {
			if (textTrack.mode === 'disabled') continue;
			shiftCues(textTrack, captionOffsetSeconds);
		}
	}

	function saveCaptionChange(change: CaptionPreferenceChange) {
		if (!profileId) return;
		saveCaptionPreferences(profileId, change).catch(() => {
			// The choice still holds for this playback.
		});
	}

	function chooseCaption(key: string | null) {
		captionChosenByUser = true;
		selectedCaptionKey = key;
		if (key === null) {
			saveCaptionChange({ subtitlesEnabled: false });
			return;
		}
		const language = captionTracks.find((track) => track.key === key)?.language;
		if (language) saveCaptionChange({ subtitlesEnabled: true, subtitleLanguage: language });
		else saveCaptionChange({ subtitlesEnabled: true });
	}

	// The C key: Off when a track shows, otherwise the track the profile would get by default.
	function toggleCaptions() {
		if (selectedCaptionKey !== null) {
			chooseCaption(null);
			flashHint('Captions off');
			return;
		}
		const wanted = defaultCaptionKey(
			captionTracks,
			{ ...preferences, subtitlesEnabled: true },
			captionLanguageOf($activeProfile)
		);
		if (wanted) {
			chooseCaption(wanted);
			flashHint('Captions on');
			return;
		}
		if (captionTracks.length > 0) openPanel('tracks');
		else flashHint('No captions found');
	}

	function chooseCaptionSize(size: SubtitleSize) {
		saveCaptionChange({ subtitleSize: size });
	}

	// A new title starts with the profile's defaults and in-sync captions.
	$effect.pre(() => {
		void mediaId;
		untrack(() => {
			captionChosenByUser = false;
			captionOffsetSeconds = 0;
			resumeAt = 0;
			lastSavedAt = 0;
			ended = false;
			currentTime = 0;
			duration = 0;
		});
	});

	$effect(() => {
		const id = mediaId;
		const forProfile = profileId;
		externalSubtitles = [];
		if (!id) return;
		let cancelled = false;
		fetchSubtitles(id, forProfile)
			.then((subtitles) => {
				if (!cancelled) externalSubtitles = subtitles;
			})
			.catch(() => {
				// Playback goes on without external captions.
			});
		return () => {
			cancelled = true;
		};
	});

	$effect(() => {
		if (captionChosenByUser) return;
		selectedCaptionKey = defaultCaptionKey(
			captionTracks,
			preferences,
			captionLanguageOf($activeProfile)
		);
	});

	$effect(() => {
		const element = videoEl;
		const key = selectedCaptionKey;
		// Re-apply when tracks appear: <track> elements render after the list changes.
		void externalSubtitles;
		void embeddedTracks;
		if (!element) return;
		applyCaptionSelection(element, key);
		applyCaptionOffset();
	});

	$effect(() => {
		void captionOffsetSeconds;
		applyCaptionOffset();
	});

	// Voice boost -----------------------------------------------------------------

	let voiceBoostOn = $state(captionPreferencesOf(get(activeProfile)).voiceBoost);
	let voiceBoost = $state<VoiceBoost | undefined>();

	function setVoiceBoost(enabled: boolean) {
		voiceBoostOn = enabled;
		saveCaptionChange({ voiceBoost: enabled });
	}

	$effect(() => {
		if (!videoEl) return;
		const boost = createVoiceBoost(videoEl);
		voiceBoost = boost;
		return () => {
			boost.destroy();
			voiceBoost = undefined;
		};
	});

	$effect(() => {
		voiceBoost?.setEnabled(voiceBoostOn);
	});

	// Source loading ---------------------------------------------------------

	function readTracks(player: Hls) {
		embeddedTracks = player.subtitleTracks.map((track, index) => ({
			key: `embedded:${index}`,
			kind: 'embedded',
			language: twoLetterLanguage(track.lang),
			label: embeddedTrackLabel(track.name, track.lang, index),
			detail: 'In the stream'
		}));
		audioTracks = player.audioTracks.map((track, index) => ({
			index,
			label: embeddedTrackLabel(track.name, track.lang, index)
		}));
		audioIndex = Math.max(0, player.audioTrack);
	}

	function chooseAudio(index: number) {
		if (hlsPlayer) hlsPlayer.audioTrack = index;
		audioIndex = index;
	}

	// After a source switch, the position of the previous link; otherwise the
	// profile's saved progress.
	function resumePosition(): Promise<number> {
		if (resumeAt > 0) return Promise.resolve(resumeAt);
		const profile = get(activeProfile);
		if (!mediaId || !profile) return Promise.resolve(0);
		return fetchResumePosition(profile.id, mediaId);
	}

	async function attachHls(element: HTMLVideoElement, url: string): Promise<Hls | null> {
		const { default: HlsPlayer } = await import('hls.js');
		if (HlsPlayer.isSupported()) {
			const player = new HlsPlayer();
			player.loadSource(url);
			player.attachMedia(element);
			player.on(HlsPlayer.Events.MANIFEST_PARSED, () => readTracks(player));
			player.on(HlsPlayer.Events.AUDIO_TRACKS_UPDATED, () => readTracks(player));
			player.on(HlsPlayer.Events.SUBTITLE_TRACKS_UPDATED, () => readTracks(player));
			player.on(HlsPlayer.Events.ERROR, (_, data) => {
				if (data.fatal) error = 'This source stopped working.';
			});
			return player;
		}
		if (!window.MediaSource && element.canPlayType('application/vnd.apple.mpegurl')) {
			// Safari: no MSE, native HLS is the only option.
			element.src = url;
			return null;
		}
		error = 'HLS is not supported in this browser (missing H.264 codec?)';
		return null;
	}

	async function loadSource(element: HTMLVideoElement, url: string, isCurrent: () => boolean) {
		const position = await resumePosition();
		if (!isCurrent()) return;
		resumeAt = position;
		buffering = true;
		ended = false;
		error = null;
		audioTracks = [];
		embeddedTracks = [];
		let attached: Hls | null = null;
		if (isHls()) attached = await attachHls(element, url);
		else element.src = url;
		if (!isCurrent()) {
			attached?.destroy();
			return;
		}
		hlsPlayer = attached;
		wantPlaying = true;
		applyIntent();
	}

	$effect(() => {
		const element = videoEl;
		const url = src;
		if (!element) return;
		// The page is still finding or resolving a source.
		if (!url) {
			element.pause();
			buffering = true;
			return;
		}
		let cancelled = false;
		loadSource(element, url, () => !cancelled);
		return () => {
			cancelled = true;
			hlsPlayer?.destroy();
			hlsPlayer = null;
		};
	});

	// Watch Together ------------------------------------------------------------

	// Path that opens this title for the others; episodes open on their series page.
	function shareRoute(id: string): string {
		if (id.startsWith('episode:')) return `${page.url.pathname}?episode=${encodeURIComponent(id)}`;
		return page.url.pathname;
	}

	// Reports the title once a source plays, so the others open it too.
	$effect(() => {
		const id = mediaId;
		if (!id || !src) return;
		together.attachPlayer({
			media: { type: 'media', mediaId: id, route: shareRoute(id), title, source: sharedSource },
			playing: () => wantPlaying,
			position: () => videoEl?.currentTime || 0
		});
	});

	$effect(() => {
		const id = mediaId;
		if (!id) return;
		return () => together.detachPlayer(id);
	});

	// Tells the others whether this player is ready; brief stalls aren't reported.
	$effect(() => {
		const id = mediaId;
		const loading = buffering || !src;
		clearTimeout(stateReportTimer);
		if (!id) return;
		if (!loading) {
			together.announcePlayerState(id, false);
			return;
		}
		stateReportTimer = setTimeout(() => together.announcePlayerState(id, true), STALL_REPORT_MS);
	});

	// Pauses while someone is still loading, resumes once everyone is ready; the
	// host then sends its position so everyone starts from the same point.
	$effect(() => {
		const isHolding = holding;
		untrack(applyIntent);
		if (wasHolding && !isHolding && together.room?.hosting) together.announcePlayback();
		wasHolding = isHolding;
	});

	// Follows the others' play, pause and seeks; waits for the metadata first.
	$effect(() => {
		const remote = together.remotePlayback;
		if (!remote || !videoEl || !duration || remote.payload.mediaId !== mediaId) return;
		if (remote.payload.heartbeat && Date.now() < localActionUntil) return;
		const target = remoteTarget(remote);
		untrack(() => {
			syncPosition(target, remote.payload.heartbeat);
			followPlaying(remote.payload.playing);
		});
	});

	// Jumps past 1s of drift; closes smaller drift by playing a bit faster or slower.
	function syncPosition(target: number, heartbeat: boolean) {
		if (!videoEl) return;
		if (heartbeat && (buffering || Date.now() < settlingUntil)) return;
		if (needsSeek(videoEl.currentTime, target)) {
			videoEl.currentTime = target;
			settlingUntil = Date.now() + SEEK_SETTLE_MS;
			setCatchUp(1);
			return;
		}
		setCatchUp(catchUpRate(videoEl.currentTime, target));
	}

	function setCatchUp(factor: number) {
		catchUpFactor = factor;
		if (videoEl) videoEl.playbackRate = speed * factor;
		clearTimeout(catchUpTimer);
		if (factor !== 1) catchUpTimer = setTimeout(() => setCatchUp(1), CATCH_UP_TIMEOUT_MS);
	}

	// Nobody advances while holding, so the sent position is still current.
	function remoteTarget(remote: RemotePlayback): number {
		if (holding) return remote.payload.position;
		return expectedPosition(remote.payload, remote.receivedAt, Date.now());
	}

	function followPlaying(shouldPlay: boolean) {
		wantPlaying = shouldPlay;
		applyIntent();
	}

	function sendHeartbeat() {
		if (!together.room?.hosting || !duration || holding) return;
		together.announcePlayback(true);
	}

	// The Watch Together panel shows the chat, or the room (code, people, Leave).
	function nextTogetherView(): 'chat' | 'room' {
		if (togetherView === 'chat') return 'room';
		return 'chat';
	}

	function togetherViewLabel(): string {
		if (togetherView === 'room') return 'Chat';
		return formatRoomCode(together.room?.code || '');
	}

	function startWithoutWaiting() {
		if (mediaId) together.startWithoutWaiting(mediaId);
	}

	function waitingText(): string {
		const names = waitingFor.map((peer) => peer.name);
		if (names.length <= 2) return `Waiting for ${names.join(' and ')}…`;
		return `Waiting for ${names.length} people…`;
	}

	// Keyboard ------------------------------------------------------------------

	function isTypingTarget(target: EventTarget | null): boolean {
		if (!(target instanceof HTMLElement)) return false;
		if (target instanceof HTMLTextAreaElement || target instanceof HTMLSelectElement) return true;
		if (target instanceof HTMLInputElement) return target.type !== 'range';
		return target.isContentEditable;
	}

	// Returns whether the key is a player shortcut.
	function runShortcut(key: string): boolean {
		switch (key) {
			case ' ':
			case 'k':
				togglePlay();
				return true;
			case 'ArrowLeft':
			case 'j':
				skipWithHint(-SKIP_SECONDS);
				return true;
			case 'ArrowRight':
			case 'l':
				skipWithHint(SKIP_SECONDS);
				return true;
			case 'ArrowUp':
				adjustVolume(VOLUME_STEP);
				return true;
			case 'ArrowDown':
				adjustVolume(-VOLUME_STEP);
				return true;
			case 'f':
				toggleFullscreen();
				return true;
			case 'm':
				toggleMute();
				return true;
			case 'c':
				toggleCaptions();
				return true;
			case 'n':
				playNext();
				return true;
			case '>':
				stepSpeed(1);
				return true;
			case '<':
				stepSpeed(-1);
				return true;
		}
		if (key.length === 1 && key >= '0' && key <= '9') {
			jumpToTenth(Number(key));
			return true;
		}
		return false;
	}

	function handleEscape() {
		if (speedMenuOpen) {
			speedMenuOpen = false;
			return;
		}
		if (panel !== null) {
			closePanel();
			return;
		}
		close();
	}

	function handleKeydown(event: KeyboardEvent) {
		if (isTypingTarget(event.target)) return;
		// The volume slider moves with the arrow keys itself.
		if (event.target instanceof HTMLInputElement && event.key.startsWith('Arrow')) return;
		if (event.ctrlKey || event.metaKey || event.altKey) return;
		if (event.key === 'Escape') {
			handleEscape();
			return;
		}
		if (!runShortcut(event.key)) return;
		event.preventDefault();
		showControls();
	}

	onMount(() => {
		together.start();
		showControls();
		const heartbeatTimer = setInterval(sendHeartbeat, HEARTBEAT_MS);
		return () => {
			clearInterval(heartbeatTimer);
			clearTimeout(hideTimer);
			clearTimeout(hintTimer);
			clearTimeout(singleClickTimer);
			clearTimeout(catchUpTimer);
			clearTimeout(stateReportTimer);
			if (document.fullscreenElement === containerEl) document.exitFullscreen().catch(() => {});
		};
	});
</script>

<svelte:window onkeydown={handleKeydown} onclick={closeSpeedMenuOnOutsideClick} />
<svelte:document onfullscreenchange={() => (fullscreen = document.fullscreenElement === containerEl)} />

<!-- Fullscreen: z-[60] renders above MediaOverlay (z-50). Inline: embeds in-page. -->
<div
	bind:this={containerEl}
	class="flex flex-col overflow-hidden bg-black text-white {inline
		? 'relative aspect-video w-full rounded-xl'
		: 'fixed inset-0 z-[60]'}"
	onmousemove={showControls}
	role="presentation"
	class:cursor-none={!controlsVisible && playing}
>
	<!-- svelte-ignore a11y_media_has_caption -->
	<video
		bind:this={videoEl}
		class="absolute inset-0 h-full w-full"
		onclick={onSurfaceClick}
		ondblclick={onSurfaceDoubleClick}
		onplay={() => {
			playing = true;
			wantPlaying = true;
			ended = false;
			scheduleHide();
		}}
		onpause={() => {
			playing = false;
			if (!holding) wantPlaying = false;
			controlsVisible = true;
			saveProgress(true);
		}}
		onwaiting={() => (buffering = true)}
		onplaying={() => (buffering = false)}
		oncanplay={() => (buffering = false)}
		onloadedmetadata={onLoadedMetadata}
		ontimeupdate={onTimeUpdate}
		ondurationchange={() => (duration = videoEl?.duration || 0)}
		onended={onEnded}
		onerror={() => (error = 'This source could not be played.')}
		onvolumechange={syncVolumeState}
		playsinline
		crossorigin="anonymous"
		data-caption-size={preferences.subtitleSize}
		data-caption-style={captionStyle}
	>
		{#each externalSubtitles as subtitle (subtitle.id)}
			<track
				kind="subtitles"
				id={subtitle.id}
				src={subtitleFileUrl(subtitle.vttUrl)}
				srclang={subtitle.language}
				label={subtitle.label}
				onload={applyCaptionOffset}
			/>
		{/each}
	</video>

	{#if hint}
		{#key hint.key}
			<div
				class="hint pointer-events-none absolute top-1/2 left-1/2 z-[6] -translate-x-1/2 -translate-y-1/2 rounded-full bg-black/70 px-6 py-3 text-lg font-semibold tabular-nums"
			>
				{hint.text}
			</div>
		{/key}
	{/if}

	{#if holding && wantPlaying && src && !shownError && !ended}
		<div
			class="absolute inset-0 z-[6] flex items-center justify-center bg-black/40"
			transition:fade={{ duration: 200 }}
		>
			<div
				class="flex flex-col items-center gap-3 rounded-3xl bg-black/70 px-8 py-6 ring-1 ring-white/10 backdrop-blur-xl"
				in:scale={{ start: 0.9, duration: 280, easing: backOut }}
			>
				<div class="flex -space-x-2">
					{#each waitingFor as peer (peer.id)}
						<PeerAvatar {peer} size={44} buffering />
					{/each}
				</div>
				<p class="text-sm font-semibold">{waitingText()}</p>
				<button
					type="button"
					class="rounded-full bg-white/10 px-4 py-2 text-xs font-semibold transition-colors hover:bg-white/20"
					onclick={startWithoutWaiting}
				>
					Start without them
				</button>
			</div>
		</div>
	{:else if buffering && !shownError && !ended}
		<div
			class="pointer-events-none absolute inset-0 flex flex-col items-center justify-center gap-3"
		>
			<span class="loading loading-spinner loading-lg text-white/60"></span>
			{#if !src}<span class="text-sm text-white/70">{status}</span>{/if}
		</div>
	{/if}

	{#if shownError}
		<div class="absolute inset-0 z-10 flex flex-col items-center justify-center gap-4">
			<p class="rounded-xl bg-black/70 px-6 py-4 text-sm text-white/90">{shownError}</p>
			<button
				type="button"
				class="rounded-full bg-white/15 px-5 py-2 text-sm font-semibold transition-colors hover:bg-white/25"
				onclick={() => {
					if (showSources) openPanel('sources');
					else close();
				}}
			>
				Choose another source
			</button>
			<button
				type="button"
				class="absolute top-5 right-5 flex h-10 w-10 items-center justify-center rounded-full bg-white/10 hover:bg-white/20"
				aria-label="Close player"
				onclick={close}
			>
				<XIcon size={18} weight="bold" />
			</button>
		</div>
	{/if}

	{#if !ended}
		<!-- Top bar: title, rating, Watch Together peers, close -->
		<div
			class="pointer-events-none absolute inset-x-0 top-0 z-[7] bg-gradient-to-b from-black/80 to-transparent px-6 pt-5 pb-14 transition-opacity duration-300"
			class:opacity-0={!controlsVisible}
		>
			<div class="flex items-center gap-4">
				<span class="min-w-0 flex-1 truncate text-lg font-semibold">{title}</span>
				<div
					class="flex items-center gap-4"
					class:pointer-events-auto={controlsVisible}
					role="presentation"
					onpointerenter={() => (pointerOverControls = true)}
					onpointerleave={() => (pointerOverControls = false)}
				>
					{#if together.others.length > 0}
						<button
							type="button"
							class="flex items-center -space-x-2 pr-1"
							aria-label="Watch Together"
							onclick={() => openPanel('together')}
						>
							{#each together.others as peer (peer.id)}
								<PeerAvatar {peer} size={30} buffering={together.isBuffering(peer.id)} />
							{/each}
						</button>
					{/if}
					{#if mediaId}
						<RatingTrio {mediaId} oninteract={showControls} />
					{/if}
					<button
						type="button"
						class="flex h-10 w-10 items-center justify-center rounded-full bg-white/10 transition-colors hover:bg-white/20"
						onclick={close}
						aria-label="Close player"
						title="Close (Esc)"
					>
						<XIcon size={18} weight="bold" />
					</button>
				</div>
			</div>
		</div>

		<!-- Big play button while paused -->
		{#if !playing && !buffering && !shownError && !holding && src}
			<button
				type="button"
				class="absolute top-1/2 left-1/2 z-[6] flex h-20 w-20 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full bg-black/55 text-white shadow-2xl ring-1 ring-white/15 backdrop-blur transition-transform hover:scale-105"
				aria-label="Play"
				onclick={togglePlay}
			>
				<PlayIcon size={36} weight="fill" />
			</button>
		{/if}

		<!-- Controls bar -->
		<div
			class="pointer-events-none absolute inset-x-0 bottom-0 z-[7] flex flex-col gap-1 bg-gradient-to-t from-black/85 to-transparent px-6 pt-16 pb-4 transition-opacity duration-300"
			class:opacity-0={!controlsVisible}
		>
			<div
				class="flex flex-col gap-1"
				class:pointer-events-auto={controlsVisible}
				role="presentation"
				onpointerenter={() => (pointerOverControls = true)}
				onpointerleave={() => (pointerOverControls = false)}
			>
				<div class="relative flex items-center gap-4">
					<div class="relative flex-1">
						{#if previewTime !== null}
							<div
								class="pointer-events-none absolute bottom-8 flex -translate-x-1/2 flex-col items-center gap-2"
								style:left="clamp(5rem, {previewPercent}%, calc(100% - 5rem))"
							>
								{#if !isHls() && src}
									<video
										bind:this={previewVideoEl}
										{src}
										muted
										playsinline
										preload="metadata"
										class="h-24 rounded-md bg-black object-cover shadow-xl ring-1 ring-white/20"
									></video>
								{/if}
								<span
									class="rounded-md bg-black/80 px-2 py-0.5 text-sm font-semibold tabular-nums"
								>
									{formatTime(previewTime)}
								</span>
							</div>
						{/if}
						<Scrubber
							{currentTime}
							{duration}
							{bufferedEnd}
							onseek={seekTo}
							onpreview={onPreview}
						/>
					</div>
					<span class="w-16 text-right font-mono text-xs tabular-nums text-white/80">
						{formatTime(remaining)}
					</span>
				</div>

				<div class="flex items-center gap-1">
					<button
						type="button"
						class={iconButtonClass()}
						onclick={togglePlay}
						aria-label={playing ? 'Pause' : 'Play'}
						title="Play / pause (Space)"
					>
						{#if playing}
							<PauseIcon size={22} weight="fill" />
						{:else}
							<PlayIcon size={22} weight="fill" />
						{/if}
					</button>
					<button
						type="button"
						class={iconButtonClass()}
						onclick={() => skipWithHint(-SKIP_SECONDS)}
						aria-label="Back {SKIP_SECONDS} seconds"
						title="Back {SKIP_SECONDS}s (←)"
					>
						<ArrowCounterClockwiseIcon size={22} />
					</button>
					<button
						type="button"
						class={iconButtonClass()}
						onclick={() => skipWithHint(SKIP_SECONDS)}
						aria-label="Forward {SKIP_SECONDS} seconds"
						title="Forward {SKIP_SECONDS}s (→)"
					>
						<ArrowClockwiseIcon size={22} />
					</button>

					<div class="group/volume flex items-center">
						<button
							type="button"
							class={iconButtonClass()}
							onclick={toggleMute}
							aria-label={muted ? 'Unmute' : 'Mute'}
							title="Mute (M)"
						>
							{#if muted || volume === 0}
								<SpeakerXIcon size={20} weight="fill" />
							{:else if volume < 0.5}
								<SpeakerLowIcon size={20} weight="fill" />
							{:else}
								<SpeakerHighIcon size={20} weight="fill" />
							{/if}
						</button>
						<input
							type="range"
							min="0"
							max="1"
							step="0.05"
							value={muted ? 0 : volume}
							class="w-0 cursor-pointer accent-white opacity-0 transition-all duration-200 group-focus-within/volume:w-24 group-focus-within/volume:opacity-100 group-hover/volume:w-24 group-hover/volume:opacity-100"
							oninput={onVolumeInput}
							aria-label="Volume"
						/>
					</div>

					<span class="ml-2 font-mono text-xs tabular-nums text-white/70">
						{formatTime(currentTime)} / {formatTime(duration)}
					</span>

					<div class="flex-1"></div>

					{#if onnext}
						<button
							type="button"
							class={textButtonClass(false)}
							onclick={playNext}
							title="Next episode (N)"
						>
							<SkipForwardIcon size={18} />
							Next Ep.
						</button>
					{/if}
					{#if showEpisodes}
						<button
							type="button"
							class={textButtonClass(panel === 'episodes')}
							onclick={() => togglePanel('episodes')}
						>
							<CardsThreeIcon size={18} />
							Episodes
						</button>
					{/if}
					{#if showSources}
						<button
							type="button"
							class={textButtonClass(panel === 'sources')}
							onclick={() => togglePanel('sources')}
						>
							<StackIcon size={18} />
							Sources
						</button>
					{/if}
					{#if mediaId}
						<button
							type="button"
							class={textButtonClass(panel === 'together')}
							onclick={() => togglePanel('together')}
						>
							<UsersThreeIcon size={18} />
							Together
						</button>
					{/if}

					<div class="relative" bind:this={speedMenuEl}>
						<button
							type="button"
							class={textButtonClass(speedMenuOpen)}
							onclick={() => (speedMenuOpen = !speedMenuOpen)}
							aria-haspopup="menu"
							aria-expanded={speedMenuOpen}
							title="Playback speed (&lt; &gt;)"
						>
							<GaugeIcon size={18} />
							{speed}x
						</button>
						{#if speedMenuOpen}
							<div
								role="menu"
								class="absolute right-0 bottom-full mb-2 flex w-32 flex-col rounded-xl bg-black/90 p-1 text-sm ring-1 ring-white/10 backdrop-blur-xl"
							>
								{#each SPEEDS as option (option)}
									<button
										type="button"
										role="menuitemradio"
										aria-checked={option === speed}
										class="flex items-center justify-between rounded-lg px-3 py-1.5 text-left transition-colors hover:bg-white/10"
										onclick={() => chooseSpeed(option)}
									>
										<span class:font-bold={option === speed}>
											{option}x{#if option === 1}&nbsp;<span class="text-xs text-white/50"
													>Normal</span
												>{/if}
										</span>
										{#if option === speed}<CheckIcon size={14} weight="bold" />{/if}
									</button>
								{/each}
							</div>
						{/if}
					</div>

					<button
						type="button"
						class={textButtonClass(panel === 'tracks' || selectedCaptionKey !== null)}
						onclick={() => togglePanel('tracks')}
						aria-label="Audio and subtitles"
						title="Audio & subtitles (C toggles captions)"
					>
						<SubtitlesIcon size={18} />
						Audio & Subtitles
					</button>

					<button
						type="button"
						class={iconButtonClass()}
						onclick={toggleFullscreen}
						aria-label="Toggle fullscreen"
						title="Fullscreen (F)"
					>
						{#if fullscreen}
							<ArrowsInIcon size={20} weight="bold" />
						{:else}
							<ArrowsOutIcon size={20} weight="bold" />
						{/if}
					</button>
				</div>
			</div>
		</div>
	{/if}

	{#if together.open}
		<TogetherOverlay />
	{/if}

	{#if ended}
		<EndScreen {title} {mediaId} {onnext} onreplay={replay} onclose={close} />
	{/if}

	{#if panel === 'sources'}
		<SourcesPanel {sources} {currentSourceId} onsource={chooseSource} onclose={closePanel} />
	{:else if panel === 'episodes' && onepisode}
		<EpisodesPanel
			{episodes}
			currentEpisodeId={mediaId}
			onepisode={chooseEpisode}
			onclose={closePanel}
		/>
	{:else if panel === 'tracks'}
		<TracksPanel
			{audioTracks}
			{audioIndex}
			{captionTracks}
			{selectedCaptionKey}
			captionSize={preferences.subtitleSize}
			{captionOffsetSeconds}
			{voiceBoostOn}
			onaudio={chooseAudio}
			oncaption={chooseCaption}
			onsize={chooseCaptionSize}
			onoffset={(seconds) => (captionOffsetSeconds = seconds)}
			onvoiceboost={setVoiceBoost}
			onclose={closePanel}
		/>
	{:else if panel === 'together'}
		<PlayerPanel title="Watch Together" onclose={closePanel}>
			{#if together.room && together.open}
				<div class="flex min-h-0 flex-1 flex-col gap-3">
					<div class="flex h-9 items-center gap-2">
						<div class="flex -space-x-2">
							{#each together.room.peers as peer (peer.id)}
								<PeerAvatar {peer} size={28} buffering={together.isBuffering(peer.id)} />
							{/each}
						</div>
						<button
							type="button"
							class="ml-auto h-8 rounded-full bg-white/10 px-3 font-mono text-xs font-semibold tracking-wider transition-colors hover:bg-white/20"
							onclick={() => (togetherView = nextTogetherView())}
						>
							{togetherViewLabel()}
						</button>
					</div>
					{#if togetherView === 'chat'}
						<TogetherChat />
					{:else}
						<div class="no-scrollbar min-h-0 flex-1 overflow-y-auto">
							<TogetherPanel />
						</div>
					{/if}
				</div>
			{:else}
				<div class="no-scrollbar min-h-0 flex-1 overflow-y-auto pt-2">
					<TogetherPanel />
				</div>
			{/if}
		</PlayerPanel>
	{/if}
</div>

<style>
	.hint {
		animation: hint-pop 900ms ease-out forwards;
	}

	@keyframes hint-pop {
		0% {
			opacity: 0;
			scale: 0.85;
		}
		15% {
			opacity: 1;
			scale: 1;
		}
		75% {
			opacity: 1;
		}
		100% {
			opacity: 0;
		}
	}

	/* Cue colour and background follow the profile's caption style. */
	video[data-caption-style='OUTLINE']::cue {
		color: white;
		background-color: transparent;
		text-shadow:
			0 0 3px black,
			0 0 3px black,
			1px 1px 2px black;
	}
	video[data-caption-style='BOX']::cue {
		color: white;
		background-color: rgb(0 0 0 / 0.75);
	}
	video[data-caption-style='YELLOW']::cue {
		color: #facc15;
		background-color: transparent;
		text-shadow:
			0 0 3px black,
			0 0 3px black,
			1px 1px 2px black;
	}

	/* Cue size follows the profile's caption size. */
	video[data-caption-size='SMALL']::cue {
		font-size: 75%;
	}
	video[data-caption-size='MEDIUM']::cue {
		font-size: 100%;
	}
	video[data-caption-size='LARGE']::cue {
		font-size: 140%;
	}
</style>
