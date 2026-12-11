<script lang="ts">
	// Audio languages as pills. Picking adds a language at the end of the order,
	// picking again removes it, but one always stays.
	import { LANGUAGE_CHOICES } from '@letsmoe/otter-app/languages';

	interface Props {
		languages: string[];
		onchange: (languages: string[]) => void;
	}

	let { languages, onchange }: Props = $props();

	function toggleLanguage(code: string) {
		if (!languages.includes(code)) {
			onchange([...languages, code]);
			return;
		}
		if (languages.length === 1) return;
		onchange(languages.filter((language) => language !== code));
	}

	function pillClass(position: number): string {
		if (position >= 0) return 'bg-base-content/20';
		return 'bg-base-content/5 text-base-content/60 hover:bg-base-content/10';
	}
</script>

<div class="flex flex-wrap gap-2">
	{#each LANGUAGE_CHOICES as choice (choice.code)}
		{@const position = languages.indexOf(choice.code)}
		<button
			type="button"
			class="rounded-full px-3 py-1 text-sm transition-colors {pillClass(position)}"
			onclick={() => toggleLanguage(choice.code)}
		>
			{#if position >= 0}{position + 1}. {/if}{choice.name}
		</button>
	{/each}
</div>
