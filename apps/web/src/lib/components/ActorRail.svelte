<script lang="ts">
	// Round portraits of actors the profile watches most; each opens the person page.
	import type { ActorCard } from '@letsmoe/otter-app/catalog';

	interface Props {
		title: string;
		actors: ActorCard[];
	}

	let { title, actors }: Props = $props();
</script>

{#if actors.length > 0}
	<section class="flex flex-col gap-3">
		<h2 class="text-base-content text-lg font-semibold">{title}</h2>
		<div class="no-scrollbar flex gap-5 overflow-x-auto py-2">
			{#each actors as actor (actor.id)}
				<a
					href="/persons/{actor.id}"
					class="group flex w-24 shrink-0 flex-col items-center gap-2 outline-none"
				>
					<span
						class="bg-base-300 group-hover:ring-base-content group-focus-visible:ring-base-content flex h-24 w-24 items-center justify-center overflow-hidden rounded-full ring-1 ring-white/10 transition-shadow group-hover:ring-2"
					>
						{#if actor.photoUrl}
							<img src={actor.photoUrl} alt="" loading="lazy" class="h-full w-full object-cover" />
						{:else}
							<span class="text-3xl opacity-20">👤</span>
						{/if}
					</span>
					<span class="text-base-content/80 line-clamp-2 text-center text-xs font-medium">
						{actor.name}
					</span>
				</a>
			{/each}
		</div>
	</section>
{/if}
