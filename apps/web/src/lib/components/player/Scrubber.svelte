<script lang="ts">
	// Progress bar with buffered and played ranges. Hovering reports the time
	// under the pointer (for a preview), dragging scrubs and seeks on release.
	interface Props {
		currentTime: number;
		duration: number;
		bufferedEnd: number;
		onseek: (seconds: number) => void;
		/** The time under the pointer while hovering or dragging, null when it leaves. */
		onpreview?: (seconds: number | null) => void;
	}

	const KEYBOARD_STEP_SECONDS = 5;

	let { currentTime, duration, bufferedEnd, onseek, onpreview }: Props = $props();

	let track = $state<HTMLDivElement>();
	let dragTime = $state<number | null>(null);
	let hovering = $state(false);

	let dragging = $derived(dragTime !== null);
	let shownTime = $derived(displayTime(dragTime, currentTime));
	let playedPercent = $derived(percentOf(shownTime));
	let bufferedPercent = $derived(percentOf(bufferedEnd));

	function displayTime(dragged: number | null, playing: number): number {
		if (dragged === null) return playing;
		return dragged;
	}

	function percentOf(seconds: number): number {
		if (!duration || !isFinite(duration)) return 0;
		return Math.min(100, Math.max(0, (seconds / duration) * 100));
	}

	function timeAt(clientX: number): number {
		if (!track || !duration) return 0;
		const rect = track.getBoundingClientRect();
		const fraction = Math.min(1, Math.max(0, (clientX - rect.left) / rect.width));
		return fraction * duration;
	}

	function onPointerDown(event: PointerEvent) {
		track?.setPointerCapture(event.pointerId);
		dragTime = timeAt(event.clientX);
		onpreview?.(dragTime);
	}

	function onPointerMove(event: PointerEvent) {
		const time = timeAt(event.clientX);
		if (dragTime !== null) dragTime = time;
		onpreview?.(time);
	}

	function onPointerUp() {
		if (dragTime === null) return;
		onseek(dragTime);
		dragTime = null;
	}

	function onPointerLeave() {
		hovering = false;
		if (dragTime === null) onpreview?.(null);
	}

	// Arrow keys on the focused bar step by 5s without reaching the player's shortcuts.
	function onKeydown(event: KeyboardEvent) {
		if (event.key === 'ArrowLeft') {
			event.stopPropagation();
			event.preventDefault();
			onseek(Math.max(0, currentTime - KEYBOARD_STEP_SECONDS));
		}
		if (event.key === 'ArrowRight') {
			event.stopPropagation();
			event.preventDefault();
			onseek(Math.min(duration, currentTime + KEYBOARD_STEP_SECONDS));
		}
	}
</script>

<div
	bind:this={track}
	class="relative flex h-6 cursor-pointer touch-none items-center"
	role="slider"
	tabindex="0"
	aria-label="Seek"
	aria-valuemin={0}
	aria-valuemax={Math.round(duration)}
	aria-valuenow={Math.round(shownTime)}
	onpointerdown={onPointerDown}
	onpointermove={onPointerMove}
	onpointerup={onPointerUp}
	onpointercancel={onPointerUp}
	onpointerenter={() => (hovering = true)}
	onpointerleave={onPointerLeave}
	onkeydown={onKeydown}
>
	<div
		class="relative w-full overflow-hidden rounded-full bg-white/20 transition-[height] duration-150 {hovering ||
		dragging
			? 'h-1.5'
			: 'h-[3px]'}"
	>
		<div class="absolute inset-y-0 left-0 bg-white/30" style:width="{bufferedPercent}%"></div>
		<div class="absolute inset-y-0 left-0 bg-white" style:width="{playedPercent}%"></div>
	</div>
	<div
		class="absolute h-3.5 w-3.5 -translate-x-1/2 rounded-full bg-white shadow-lg transition-transform duration-150 {hovering ||
		dragging
			? 'scale-100'
			: 'scale-0'}"
		style:left="{playedPercent}%"
	></div>
</div>
