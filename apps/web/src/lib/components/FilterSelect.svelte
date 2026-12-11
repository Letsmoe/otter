<script lang="ts">
	// Pill showing "Label: choice" that opens a dropdown menu below it.
	import CaretDownIcon from 'phosphor-svelte/lib/CaretDownIcon';
	import CheckIcon from 'phosphor-svelte/lib/CheckIcon';

	interface Props {
		label: string;
		options: { value: string; label: string }[];
		selected: string;
		onselect: (value: string) => void;
		/** False shows only the choice, e.g. "Season 1". */
		showLabel?: boolean;
	}

	let { label, options, selected, onselect, showLabel = true }: Props = $props();

	let open = $state(false);

	let selectedLabel = $derived(options.find((option) => option.value === selected)?.label || '');
	// Filters dim while on their default; a plain chooser always reads as set.
	let isActive = $derived(!showLabel || selected !== options[0]?.value);

	function choose(value: string) {
		open = false;
		onselect(value);
	}

	function pillClass(): string {
		if (isActive) return 'bg-base-content/15 text-base-content';
		return 'bg-base-200 text-base-content/60 hover:text-base-content';
	}

	function optionClass(value: string): string {
		if (value === selected) return 'bg-base-content/10 text-base-content font-medium';
		return 'text-base-content/70 hover:bg-base-content/5 hover:text-base-content';
	}
</script>

<svelte:window onkeydown={(event) => event.key === 'Escape' && (open = false)} />

<div class="relative shrink-0">
	<button
		type="button"
		class="flex h-8 items-center gap-1.5 rounded-full px-3.5 text-[13px] transition-colors {pillClass()}"
		aria-haspopup="listbox"
		aria-expanded={open}
		onclick={() => (open = !open)}
	>
		{#if showLabel}{label}:{/if}
		{selectedLabel}
		<CaretDownIcon size={13} class="transition-transform {open ? 'rotate-180' : ''}" />
	</button>

	{#if open}
		<button
			type="button"
			class="fixed inset-0 z-40 cursor-default"
			aria-label="Close"
			onclick={() => (open = false)}
		></button>
		<div
			role="listbox"
			aria-label={label}
			class="border-base-300 bg-base-200 absolute top-full left-0 z-50 mt-1.5 flex max-h-72 min-w-44 flex-col overflow-y-auto rounded-xl border p-1 shadow-2xl"
		>
			{#each options as option (option.value)}
				<button
					type="button"
					role="option"
					aria-selected={option.value === selected}
					class="flex h-9 items-center justify-between gap-4 rounded-lg px-3 text-left text-[13px] whitespace-nowrap {optionClass(option.value)}"
					onclick={() => choose(option.value)}
				>
					{option.label}
					{#if option.value === selected}<CheckIcon size={14} />{/if}
				</button>
			{/each}
		</div>
	{/if}
</div>
