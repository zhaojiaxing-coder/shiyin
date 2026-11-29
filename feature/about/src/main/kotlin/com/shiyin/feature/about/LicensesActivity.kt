package com.shiyin.feature.about

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.shiyin.core.designsystem.theme.ShiyinTheme
import com.shiyin.feature.about.databinding.ActivityLicensesBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 完全传统的 Activity：XML 布局 + ViewBinding + RecyclerView。
 *
 * 与 Compose 页面的关系：
 * - 本页由 Compose 的「关于」页通过 Intent 启动；
 * - 布局中间的 ComposeView 又嵌了一段 Compose，形成双向互操作。
 */
@AndroidEntryPoint
class LicensesActivity : ComponentActivity() {

    @Inject
    lateinit var licenseRepository: LicenseRepository

    private lateinit var binding: ActivityLicensesBinding
    private val adapter = LicenseAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityLicensesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.licenseList.layoutManager = LinearLayoutManager(this)
        binding.licenseList.adapter = adapter

        // View -> Compose：ComposeView 是 View 体系里的一个普通子 View。
        binding.licenseHeader.setContent {
            ShiyinTheme(dynamicColor = false) {
                Text(
                    text = stringResource(R.string.licenses_compose_header),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        lifecycleScope.launch {
            adapter.submitList(licenseRepository.load())
        }
    }
}
