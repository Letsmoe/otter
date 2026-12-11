<script lang="ts">
	// Card with an icon, a title and a chevron linking to the full page.
	import type { Component, Snippet } from 'svelte';
	import CaretRightIcon from 'phosphor-svelte/lib/CaretRightIcon';

	interface Props {
		title: string;
		href: string;
		icon: Component<{ size?: number; weight?: 'regular' | 'fill' }>;
		children: Snippet;
	}

	let { title, href, icon: Icon, children }: Props = $props();
</script>

<section class="border-base-300 bg-base-200 flex flex-col gap-3 rounded-xl border p-5">
	<a {href} class="group flex items-center gap-3">
		<Icon size={22} weight="fill" />
		<h2 class="flex-1 text-base font-semibold">{title}</h2>
		<CaretRightIcon
			size={18}
			class="opacity-50 transition-transform group-hover:translate-x-0.5 group-hover:opacity-100"
		/>
	</a>
	{@render children()}
</section>
