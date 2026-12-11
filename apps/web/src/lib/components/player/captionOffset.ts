// Shifts the cues of a caption track in time, remembering the file's own times.
const originalTimes = new WeakMap<TextTrackCue, { start: number; end: number }>();

function originalTimesOf(cue: TextTrackCue): { start: number; end: number } {
	const known = originalTimes.get(cue);
	if (known) return known;
	const original = { start: cue.startTime, end: cue.endTime };
	originalTimes.set(cue, original);
	return original;
}

/** Sets every loaded cue to its file time plus the offset (positive = later). */
export function shiftCues(textTrack: TextTrack, offsetSeconds: number) {
	if (!textTrack.cues) return;
	for (const cue of Array.from(textTrack.cues)) {
		const original = originalTimesOf(cue);
		cue.startTime = original.start + offsetSeconds;
		cue.endTime = original.end + offsetSeconds;
	}
}
