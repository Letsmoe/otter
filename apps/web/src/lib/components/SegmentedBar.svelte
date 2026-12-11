<script lang="ts" generics="Value extends string">
	// Row of pill buttons where exactly one option is selected.
	interface Props {
		options: { value: Value; label: string }[];
		selected: Value;
		onselect: (value: Value) => void;
	}

	let { options, selected, onselect }: Props = $props();

	function optionClass(value: Value): string {
		if (value === selected) return 'bg-base-content text-base-100';
		return 'text-base-content/60 hover:bg-base-content/10 hover:text-base-content';
	}
</script>

<div class="bg-base-200 inline-flex gap-1 rounded-full p-1" role="tablist">
	{#each options as option (option.value)}
		<button
			type="button"
			role="tab"
			aria-selected={option.value === selected}
			class="h-8 rounded-full px-4 text-[13px] font-medium transition-colors {optionClass(option.value)}"
			onclick={() => onselect(option.value)}
		>
			{option.label}
		</button>
	{/each}
</div>
