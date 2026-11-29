package com.shiyin.core.data.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImportValidatorTest {

    // Spec: SPEC-IMPORT-02
    @Test
    fun `non audio mime is rejected`() {
        assertThat(ImportValidator.error("text/plain", 1024)).isEqualTo(ImportError.NOT_AUDIO)
        assertThat(ImportValidator.error("application/json", 1024)).isEqualTo(ImportError.NOT_AUDIO)
        assertThat(ImportValidator.error("", 1024)).isEqualTo(ImportError.NOT_AUDIO)
    }

    // Spec: SPEC-IMPORT-02
    @Test
    fun `empty file is rejected`() {
        assertThat(ImportValidator.error("audio/mpeg", 0)).isEqualTo(ImportError.EMPTY_FILE)
        assertThat(ImportValidator.error("audio/mpeg", -1)).isEqualTo(ImportError.EMPTY_FILE)
    }

    // Spec: SPEC-IMPORT-02
    @Test
    fun `file larger than the cap is rejected`() {
        assertThat(ImportValidator.error("audio/flac", ImportValidator.MAX_BYTES + 1))
            .isEqualTo(ImportError.TOO_LARGE)
    }

    // Spec: SPEC-IMPORT-02
    @Test
    fun `normal audio file passes validation`() {
        assertThat(ImportValidator.error("audio/mpeg", 5L * 1024 * 1024)).isNull()
        assertThat(ImportValidator.error("audio/mp4", ImportValidator.MAX_BYTES)).isNull()
    }
}
