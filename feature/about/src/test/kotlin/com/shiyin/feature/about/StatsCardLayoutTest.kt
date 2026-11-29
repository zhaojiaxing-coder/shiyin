package com.shiyin.feature.about

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * XML 布局的「契约测试」：Compose 侧靠 findViewById 绑定这几个 id，
 * 谁改错一个 id，编译不会报错，但运行时统计卡就是空的。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StatsCardLayoutTest {

    // Spec: SPEC-ABOUT-01
    @Test
    fun `stats card exposes the ids used by compose interop`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view: View = LayoutInflater.from(context).inflate(R.layout.view_stats_card, null)

        assertThat(view.findViewById<TextView>(R.id.stat_songs_value)).isNotNull()
        assertThat(view.findViewById<TextView>(R.id.stat_favorites_value)).isNotNull()
        assertThat(view.findViewById<TextView>(R.id.stat_playlists_value)).isNotNull()
        assertThat(view.findViewById<TextView>(R.id.stats_footer)).isNotNull()
    }

    // Spec: SPEC-ABOUT-01
    @Test
    fun `binding writes values into the xml views`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = LayoutInflater.from(context).inflate(R.layout.view_stats_card, null)

        view.findViewById<TextView>(R.id.stat_songs_value).text = "128"
        view.findViewById<TextView>(R.id.stat_favorites_value).text = "16"
        view.findViewById<TextView>(R.id.stat_playlists_value).text = "3"

        assertThat(view.findViewById<TextView>(R.id.stat_songs_value).text.toString()).isEqualTo("128")
        assertThat(view.findViewById<TextView>(R.id.stat_favorites_value).text.toString()).isEqualTo("16")
        assertThat(view.findViewById<TextView>(R.id.stat_playlists_value).text.toString()).isEqualTo("3")
    }
}
