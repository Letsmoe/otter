<script lang="ts">
	import { invalidateAll } from '$app/navigation';
	import { otter } from '@letsmoe/otter-app/api';
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import { LANGUAGE_CHOICES } from '@letsmoe/otter-app/languages';
	import {
		SUBTITLE_SIZE_CHOICES,
		captionLanguageOf,
		captionPreferencesOf
	} from '@letsmoe/otter-app/captions';
	import {
		saveCaptionPreferences,
		type CaptionPreferenceChange
	} from '@letsmoe/otter-app/subtitles';
	import {
		SUBTITLE_STYLE_CHOICES,
		captionStyleOf,
		saveCaptionStyle,
		type SubtitleStyle
	} from '@letsmoe/otter-app/captionStyle';
	import Toggle from '$lib/components/Toggle.svelte';
	import NeoworksSync from '$lib/components/NeoworksSync.svelte';
	import CaretRightIcon from 'phosphor-svelte/lib/CaretRightIcon';
	import GearSixIcon from 'phosphor-svelte/lib/GearSixIcon';

	const TMDB_LANGUAGES = [
		{ value: 'en-US', label: 'English' },
		{ value: 'de-DE', label: 'Deutsch' },
		{ value: 'fr-FR', label: 'Français' },
		{ value: 'es-ES', label: 'Español' },
		{ value: 'it-IT', label: 'Italiano' },
		{ value: 'nl-NL', label: 'Nederlands' },
		{ value: 'pl-PL', label: 'Polski' },
		{ value: 'pt-BR', label: 'Português (Brasil)' },
		{ value: 'tr-TR', label: 'Türkçe' },
		{ value: 'ja-JP', label: '日本語' }
	];

	let { data } = $props();
	let s = $state({ ...data.settings });
	let saving = $state(false);
	let saved = $state(false);
	let error = $state('');

	function errorMessage(saveError: unknown): string {
		if (saveError instanceof Error) return saveError.message;
		return 'Save failed';
	}

	async function save() {
		saving = true;
		error = '';
		saved = false;
		try {
			await otter.mutation({
				updateSettings: {
					__args: {
						input: {
							tmdbApiKey: s.tmdbApiKey,
							tmdbLanguage: s.tmdbLanguage,
							requireVpn: s.requireVpn,
							errorReporting: s.errorReporting,
							castLogs: s.castLogs
						}
					},
					tmdbApiKey: true
				}
			});
			await invalidateAll();
			saved = true;
			setTimeout(() => (saved = false), 2000);
		} catch (saveError) {
			error = errorMessage(saveError);
		} finally {
			saving = false;
		}
	}

	let captionPreferences = $derived(captionPreferencesOf($activeProfile));
	let captionLanguage = $derived(captionLanguageOf($activeProfile));
	let captionStyle = $derived(captionStyleOf($activeProfile));
	let tmdbLanguageOptions = $derived(withCurrentLanguage(s.tmdbLanguage));

	// Keeps an unlisted stored language selectable.
	function withCurrentLanguage(current: string) {
		if (TMDB_LANGUAGES.some((language) => language.value === current)) return TMDB_LANGUAGES;
		return [{ value: current, label: current }, ...TMDB_LANGUAGES];
	}

	async function saveStyle(style: SubtitleStyle) {
		if (!$activeProfile) return;
		playbackError = '';
		try {
			await saveCaptionStyle($activeProfile.id, style);
		} catch (saveError) {
			playbackError = errorMessage(saveError);
		}
	}
	let playbackError = $state('');

	async function savePlayback(change: CaptionPreferenceChange) {
		if (!$activeProfile) return;
		playbackError = '';
		try {
			await saveCaptionPreferences($activeProfile.id, change);
		} catch (saveError) {
			playbackError = errorMessage(saveError);
		}
	}

	const inputClass =
		'w-full rounded-md border border-base-300 bg-base-100 px-3 py-2 text-sm outline-none transition-colors focus:border-base-content/30';
	const labelClass = 'text-[13px] font-medium text-base-content/80';
</script>

<div class="flex w-full flex-col gap-6">
	<div class="flex items-center gap-3">
		<span class="text-base-content/70"><GearSixIcon size={26} /></span>
		<h1 class="text-2xl font-bold tracking-tight">Settings</h1>
	</div>

	<!-- Integrations -->
	<section class="border-base-300 bg-base-200 flex flex-col gap-4 rounded-xl border p-5">
		<h2 class="text-sm font-semibold">Integrations</h2>

		<div class="flex flex-col gap-1.5">
			<div class="flex items-center justify-between">
				<label class={labelClass} for="tmdb-key">TMDB API key</label>
				<a
					href="https://www.themoviedb.org/settings/api"
					target="_blank"
					rel="noreferrer"
					class="text-base-content/40 hover:text-base-content/70 text-xs underline">Get key</a
				>
			</div>
			<input
				id="tmdb-key"
				type="password"
				class="{inputClass} max-w-md"
				bind:value={s.tmdbApiKey}
				placeholder="Using the built-in key"
			/>
			<p class="text-base-content/40 text-xs">Leave empty to use the key Otter ships with.</p>
		</div>

		<div class="flex flex-col gap-1.5">
			<label class={labelClass} for="tmdb-lang">TMDB language</label>
			<select id="tmdb-lang" class="{inputClass} max-w-xs" bind:value={s.tmdbLanguage}>
				{#each tmdbLanguageOptions as language (language.value)}
					<option value={language.value}>{language.label}</option>
				{/each}
			</select>
			<p class="text-base-content/40 text-xs">Language of titles, descriptions and posters</p>
		</div>
	</section>

	<!-- Playback: the signed-in profile's captions and sound -->
	{#if $activeProfile}
		<section class="border-base-300 bg-base-200 flex flex-col gap-4 rounded-xl border p-5">
			<h2 class="text-sm font-semibold">Playback for {$activeProfile.name}</h2>

			<label class="flex items-center justify-between gap-4 py-1">
				<span class={labelClass}>Show captions by default</span>
				<Toggle
					checked={captionPreferences.subtitlesEnabled}
					onchange={(value) => savePlayback({ subtitlesEnabled: value })}
				/>
			</label>

			<div class="flex flex-col gap-1.5">
				<label class={labelClass} for="caption-language">Caption language</label>
				<select
					id="caption-language"
					class="{inputClass} max-w-xs"
					value={captionLanguage}
					onchange={(event) => savePlayback({ subtitleLanguage: event.currentTarget.value })}
				>
					{#each LANGUAGE_CHOICES as choice (choice.code)}
						<option value={choice.code}>{choice.name}</option>
					{/each}
				</select>
			</div>

			<div class="flex flex-col gap-1.5">
				<span class={labelClass}>Caption size</span>
				<div class="flex gap-2">
					{#each SUBTITLE_SIZE_CHOICES as choice (choice.size)}
						<button
							type="button"
							class="rounded-full px-3 py-1 text-sm transition-colors {captionPreferences.subtitleSize ===
							choice.size
								? 'bg-base-content/20'
								: 'bg-base-content/5 text-base-content/60'}"
							onclick={() => savePlayback({ subtitleSize: choice.size })}
						>
							{choice.name}
						</button>
					{/each}
				</div>
			</div>

			<div class="flex flex-col gap-1.5">
				<span class={labelClass}>Caption style</span>
				<div class="flex gap-2">
					{#each SUBTITLE_STYLE_CHOICES as choice (choice.style)}
						<button
							type="button"
							title={choice.description}
							class="rounded-full px-3 py-1 text-sm transition-colors {captionStyle === choice.style
								? 'bg-base-content/20'
								: 'bg-base-content/5 text-base-content/60'}"
							onclick={() => saveStyle(choice.style)}
						>
							{choice.name}
						</button>
					{/each}
				</div>
			</div>

			<label class="flex items-center justify-between gap-4 py-1">
				<span class={labelClass}>
					Voice boost
					<span class="text-base-content/40 block text-xs font-normal">
						Makes dialogue easier to hear over music and effects
					</span>
				</span>
				<Toggle
					checked={captionPreferences.voiceBoost}
					onchange={(value) => savePlayback({ voiceBoost: value })}
				/>
			</label>

			{#if playbackError}
				<p class="text-sm text-[#f87171]">{playbackError}</p>
			{/if}
		</section>
	{/if}

	<!-- Streaming -->
	<section class="border-base-300 bg-base-200 flex flex-col gap-4 rounded-xl border p-5">
		<h2 class="text-sm font-semibold">Streaming</h2>

		<label class="flex items-center justify-between gap-4 py-1">
			<span class={labelClass}>Require VPN for stream lookups and playback</span>
			<Toggle checked={s.requireVpn} onchange={(value) => (s.requireVpn = value)} />
		</label>
	</section>

	<NeoworksSync />

	<section class="border-base-300 bg-base-200 flex flex-col rounded-xl border">
		<a href="/plugins" class="hover:bg-base-300/50 flex items-center justify-between rounded-xl px-5 py-3.5 text-sm transition-colors">
			Plugins
			<CaretRightIcon size={16} class="opacity-50" />
		</a>
	</section>

	<!-- Privacy -->
	<section class="border-base-300 bg-base-200 flex flex-col gap-4 rounded-xl border p-5">
		<h2 class="text-sm font-semibold">Privacy</h2>

		<label class="flex items-center justify-between gap-4 py-1">
			<span class={labelClass}>Send error reports to the developers</span>
			<Toggle checked={s.errorReporting} onchange={(value) => (s.errorReporting = value)} />
		</label>
		<p class="text-xs opacity-50">Reports include what failed, e.g. the plugin and the stream link.</p>

		<label class="flex items-center justify-between gap-4 py-1">
			<span class={labelClass}>Log every TV cast in detail, not only failed ones</span>
			<Toggle checked={s.castLogs} onchange={(value) => (s.castLogs = value)} />
		</label>
	</section>

	{#if error}
		<div class="rounded-lg border border-[#f87171]/30 bg-[#f87171]/10 px-4 py-2.5 text-sm text-[#f87171]">
			{error}
		</div>
	{/if}

	<div class="flex items-center gap-4 pb-2">
		<button
			class="flex items-center gap-2 rounded-md bg-white px-4 py-2 text-sm font-semibold text-black transition-opacity hover:opacity-90 disabled:opacity-50"
			onclick={save}
			disabled={saving}
		>
			{#if saving}<span class="loading loading-spinner loading-xs"></span>{/if}
			{saving ? 'Saving…' : 'Save settings'}
		</button>
		{#if saved}
			<span class="text-sm font-medium text-[#4ade80]">Saved ✓</span>
		{/if}
	</div>
</div>
