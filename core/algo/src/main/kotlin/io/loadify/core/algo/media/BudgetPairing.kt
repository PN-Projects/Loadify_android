package io.loadify.core.algo.media

/**
 * Choose one video stream and one audio stream maximising `score(v) + score(a)`
 * subject to `size(v) + size(a) ≤ budget`. Used for "Smallest that's still good" and the mobile
 * data saver.
 *
 * Two pointers don't work because score is not monotone in size. Instead: sort audio by size,
 * build a prefix maximum of score, and binary-search the largest affordable audio prefix for each
 * video. Time O(V log A + A log A), space O(A).
 */
object BudgetPairing {

    /** A candidate stream: [size] in bytes (must be known), [score] from `FormatTraits.score`. */
    data class Candidate(val id: String, val size: Long, val score: Long)

    data class Pair(val video: Candidate, val audio: Candidate) {
        val score: Long get() = video.score + audio.score
        val size: Long get() = video.size + audio.size
    }

    /**
     * Returns the best pair within [budget], or null when no pair fits. Ties on score prefer the
     * smaller total size (cheaper for the same quality).
     */
    fun bestPair(videos: List<Candidate>, audios: List<Candidate>, budget: Long): Pair? {
        if (videos.isEmpty() || audios.isEmpty() || budget < 0) return null
        val sorted = audios.sortedBy { it.size }
        val sizes = LongArray(sorted.size) { sorted[it].size }
        // prefixBest[i] = index (in sorted) of the best-scoring audio among sorted[0..i].
        val prefixBest = IntArray(sorted.size)
        for (i in sorted.indices) {
            prefixBest[i] = if (i == 0 || better(sorted[i], sorted[prefixBest[i - 1]])) i else prefixBest[i - 1]
        }
        var best: Pair? = null
        for (v in videos) {
            // Best audio that still fits next to this video: binary search over the size prefix.
            val idx = upperBound(sizes, budget - v.size) - 1
            val candidate = if (v.size <= budget && idx >= 0) Pair(v, sorted[prefixBest[idx]]) else null
            if (candidate != null && (best == null || candidate.beats(best))) best = candidate
        }
        return best
    }

    private fun Pair.beats(other: Pair): Boolean = score > other.score || (score == other.score && size < other.size)

    /** Higher score wins; equal score prefers the smaller stream. */
    private fun better(a: Candidate, b: Candidate): Boolean =
        a.score > b.score || (a.score == b.score && a.size < b.size)

    /** First index whose value is > [key] in an ascending array. O(log n). */
    internal fun upperBound(sorted: LongArray, key: Long): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] <= key) lo = mid + 1 else hi = mid
        }
        return lo
    }
}
