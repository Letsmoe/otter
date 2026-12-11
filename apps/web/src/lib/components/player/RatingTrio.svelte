<script lang="ts">
	// Three rating buttons (Not for me, I like this, Love this) for the player.
	import type { Component } from 'svelte';
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import { clearUserRating, fetchUserRating, setUserRating } from '@letsmoe/otter-app/discovery';
	import ThumbsDownIcon from 'phosphor-svelte/lib/ThumbsDownIcon';
	import ThumbsUpIcon from 'phosphor-svelte/lib/ThumbsUpIcon';
	import HeartIcon from 'phosphor-svelte/lib/HeartIcon';

	const RATINGS: {
		label: string;
		value: number;
		icon: Component<{ size?: number; weight?: 'regular' | 'fill' }>;
	}[] = [
		{ label: 'Not for me', value: 2, icon: ThumbsDownIcon },
		{ label: 'I like this', value: 7.5, icon: ThumbsUpIcon },
		{ label: 'Love this!', value: 10, icon: HeartIcon }
	];

	interface Props {
		mediaId: string;
		/** Keeps the controls up while rating. */
		oninteract?: () => void;
	}

	let { mediaId, oninteract }: Props = $props();

	let rating = $state<number | null>(null);

	$effect(() => {
		const profile = $activeProfile;
		const id = mediaId;
		if (!profile) return;
		let cancelled = false;
		fetchUserRating(profile.id, id).then((value) => {
			if (!cancelled) rating = value;
		});
		return () => {
			cancelled = true;
		};
	});

	function weightOf(value: number): 'fill' | 'regular' {
		if (value === rating) return 'fill';
		return 'regular';
	}

	function buttonClass(value: number): string {
		if (value === rating) return 'bg-white text-black';
		return 'bg-white/10 text-white hover:bg-white/20';
	}

	// Choosing the current rating again clears it.
	async function rate(value: number) {
		oninteract?.();
		const profile = $activeProfile;
		if (!profile) return;
		if (rating === value) {
			await clearUserRating(profile.id, mediaId);
			rating = null;
			return;
		}
		await setUserRating(profile.id, mediaId, value);
		rating = value;
	}
</script>

<div class="flex gap-2">
	{#each RATINGS as option (option.value)}
		<button
			type="button"
			class="flex h-9 w-9 items-center justify-center rounded-full transition-colors {buttonClass(
				option.value
			)}"
			aria-label={option.label}
			aria-pressed={option.value === rating}
			title={option.label}
			onclick={() => rate(option.value)}
		>
			<option.icon size={18} weight={weightOf(option.value)} />
		</button>
	{/each}
</div>
