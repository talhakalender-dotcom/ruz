package com.talha.ruz.ui

/**
 * Uygulamanın dışından (widget, bildirim) gelen istek. [nonce] her istekte değişir; aynı istek tekrar gelse de çalışsın diye.
 */
data class LaunchAction(val kind: String, val nonce: Long, val taskId: String? = null) {
    companion object {
        /** Hızlı notlar sekmesinde yeni görev paneli. */
        const val CAPTURE = "capture"

        /** [taskId] görevinin detayını aç. */
        const val OPEN_TASK = "open"
    }
}
