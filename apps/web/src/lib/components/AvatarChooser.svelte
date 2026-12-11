<script lang="ts">
	// Desktop icon picker: the current icon, a tab per avatar set (Otters,
	// Movie Heroes, Monsters…) and that set's icons. Selection rings use `ring`,
	// not `border-2`: the theme's `.border-2` is a border colour and overrides
	// Tailwind's border colour utilities.
	import { untrack } from 'svelte';
	import { AVATAR_SETS, avatarImage, type AvatarSet } from '@letsmoe/otter-app/avatars';

	interface Props {
		selected: string;
		onselect: (avatarId: string) => void;
	}

	let { selected, onselect }: Props = $props();

	// The set holding the current icon starts open.
	let activeSetKey = $state(untrack(initialSetKey));

	function initialSetKey(): string {
		const selectedSet = AVATAR_SETS.find((set) => set.avatars.includes(selected));
		if (selectedSet) return selectedSet.key;
		return AVATAR_SETS[0].key;
	}

	function activeSet(): AvatarSet {
		const set = AVATAR_SETS.find((candidate) => candidate.key === activeSetKey);
		if (set) return set;
		return AVATAR_SETS[0];
	}

	function tabClass(set: AvatarSet): string {
		if (set.key === activeSetKey) return 'bg-base-content text-base-100';
		return 'bg-base-content/5 text-base-content/60 hover:bg-base-content/10 hover:text-base-content';
	}

	function tileClass(avatarId: string): string {
		if (avatarId === selected) return 'ring-2 ring-base-content ring-offset-2 ring-offset-base-100';
		return 'opacity-80 hover:opacity-100 hover:ring-2 hover:ring-base-content/30';
	}
</script>

<div class="flex flex-col gap-4">
	<div class="flex items-center gap-4">
		<img src={avatarImage(selected, '')} alt="" class="h-20 w-20 rounded-2xl" />
		<div class="flex flex-col gap-1">
			<span class="text-sm font-medium">Avatar</span>
			<span class="text-base-content/50 text-xs">Pick one from a set below</span>
		</div>
	</div>

	<div class="flex flex-wrap gap-2" role="tablist" aria-label="Avatar sets">
		{#each AVATAR_SETS as set (set.key)}
			<button
				type="button"
				role="tab"
				aria-selected={set.key === activeSetKey}
				class="rounded-full px-3 py-1 text-xs font-medium transition-colors {tabClass(set)}"
				onclick={() => (activeSetKey = set.key)}
			>
				{set.label}
			</button>
		{/each}
	</div>

	<div class="grid grid-cols-6 gap-3" role="tabpanel">
		{#each activeSet().avatars as avatarId (avatarId)}
			<button
				type="button"
				class="aspect-square overflow-hidden rounded-xl transition-all {tileClass(avatarId)}"
				aria-label={avatarId}
				aria-pressed={avatarId === selected}
				onclick={() => onselect(avatarId)}
			>
				<img src={avatarImage(avatarId, '')} alt="" loading="lazy" class="h-full w-full" />
			</button>
		{/each}
	</div>
</div>
