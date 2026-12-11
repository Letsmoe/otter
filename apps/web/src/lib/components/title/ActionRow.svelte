<script lang="ts">
	// The secondary actions under a title's description: My List, Download,
	// Share, Watch Together and the rating.
	import WatchlistButton from '$lib/components/WatchlistButton.svelte';
	import RatingButtons from '$lib/components/RatingButtons.svelte';
	import DownloadButton from '$lib/components/downloads/DownloadButton.svelte';
	import ShareButton from './ShareButton.svelte';
	import TogetherButton from '$lib/components/together/TogetherButton.svelte';

	interface Props {
		mediaId: string;
		title: string;
		shareUrl: string;
		/** Movie or episode to offer a download for; no button when unset. */
		downloadMediaId?: string;
		downloadTitle?: string;
	}

	let { mediaId, title, shareUrl, downloadMediaId, downloadTitle }: Props = $props();
</script>

<div class="flex flex-wrap items-end gap-x-4 gap-y-3">
	<WatchlistButton {mediaId} />
	{#if downloadMediaId}
		<DownloadButton mediaId={downloadMediaId} title={downloadTitle || title} />
	{/if}
	<ShareButton {title} url={shareUrl} />
	<TogetherButton />
	<RatingButtons {mediaId} />
</div>
