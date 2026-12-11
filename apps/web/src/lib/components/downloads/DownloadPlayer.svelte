<script lang="ts">
	// Plays a finished download from its local file.
	import type { DownloadItem } from '@letsmoe/otter-app/downloads';
	import VideoPlayer from '$lib/components/VideoPlayer.svelte';

	interface Props {
		item: DownloadItem;
		/** The next downloaded episode of the same series, when there is one. */
		onnext?: () => void;
		onclose: () => void;
	}

	let { item, onnext, onclose }: Props = $props();

	function title(): string {
		if (!item.episode) return item.titleName;
		const code = `S${item.episode.seasonNumber}:E${item.episode.episodeNumber}`;
		return `${item.titleName} · ${code} ${item.episode.name || ''}`.trim();
	}
</script>

<VideoPlayer
	src={item.url || ''}
	mimeType={item.mimeType || ''}
	title={title()}
	mediaId={item.mediaId}
	{onnext}
	{onclose}
/>
