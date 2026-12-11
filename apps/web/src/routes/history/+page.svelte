<script lang="ts">
	// Watch History: what the profile watched, newest first, grouped by day,
	// with each title's progress.
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import { detailPath, fetchHistory, type RailItem } from '@letsmoe/otter-app/discovery';
	import { notificationAge } from '@letsmoe/otter-app/notifications';

	const HISTORY_LIMIT = 100;

	interface Day {
		label: string;
		items: RailItem[];
	}

	let items = $state<RailItem[]>([]);
	let loaded = $state(false);

	let days = $derived(groupByDay(items));

	$effect(() => {
		const profile = $activeProfile;
		if (!profile) return;
		let cancelled = false;
		fetchHistory(profile.id, HISTORY_LIMIT).then((result) => {
			if (cancelled) return;
			items = result;
			loaded = true;
		});
		return () => {
			cancelled = true;
		};
	});

	function dayLabel(item: RailItem): string {
		if (!item.watchedAt) return 'Earlier';
		return notificationAge(item.watchedAt);
	}

	function groupByDay(watched: RailItem[]): Day[] {
		const groups: Day[] = [];
		for (const item of watched) {
			const label = dayLabel(item);
			const last = groups.at(-1);
			if (last && last.label === label) {
				last.items.push(item);
				continue;
			}
			groups.push({ label, items: [item] });
		}
		return groups;
	}

	function progressPercent(item: RailItem): number {
		if (item.progress === undefined) return 0;
		return item.progress * 100;
	}
</script>

<div class="flex flex-col gap-6">
	<h1 class="text-3xl font-bold">Watch History</h1>

	{#if loaded && items.length === 0}
		<div class="flex flex-col items-center gap-4 py-24 text-center">
			<span class="text-6xl opacity-10">🕑</span>
			<p class="text-base-content/40">Nothing watched yet</p>
		</div>
	{/if}

	{#each days as day, dayIndex (`${dayIndex}-${day.label}`)}
		<section class="flex flex-col gap-3">
			<h2 class="text-base-content/50 text-xs font-semibold tracking-wider uppercase">{day.label}</h2>
			<div class="grid grid-cols-1 gap-3 lg:grid-cols-2 2xl:grid-cols-3">
				{#each day.items as item, index (`${index}-${item.id}`)}
					<a
						href={detailPath(item)}
						class="border-base-300 bg-base-200 hover:bg-base-300/60 flex items-center gap-4 rounded-xl border p-3 transition-colors"
					>
						<span class="bg-base-300 relative aspect-video w-44 shrink-0 overflow-hidden rounded-lg">
							{#if item.backdropUrl}
								<img src={item.backdropUrl} alt="" loading="lazy" class="h-full w-full object-cover" />
							{/if}
							{#if item.progress !== undefined}
								<span class="absolute inset-x-0 bottom-0 h-1 bg-white/25">
									<span class="bg-error block h-full" style:width="{progressPercent(item)}%"></span>
								</span>
							{/if}
						</span>
						<span class="flex min-w-0 flex-col gap-0.5">
							<span class="line-clamp-2 text-sm font-semibold">{item.title}</span>
							{#if item.subtitle}
								<span class="text-base-content/50 line-clamp-1 text-xs">{item.subtitle}</span>
							{/if}
						</span>
					</a>
				{/each}
			</div>
		</section>
	{/each}
</div>
