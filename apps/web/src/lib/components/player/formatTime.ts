/** "1:02:03" or "2:03"; "0:00" for unknown durations. */
export function formatTime(seconds: number): string {
	if (!isFinite(seconds) || seconds < 0) return '0:00';
	const hours = Math.floor(seconds / 3600);
	const minutes = Math.floor((seconds % 3600) / 60);
	const secondsPart = Math.floor(seconds % 60)
		.toString()
		.padStart(2, '0');
	if (hours > 0) return `${hours}:${minutes.toString().padStart(2, '0')}:${secondsPart}`;
	return `${minutes}:${secondsPart}`;
}
