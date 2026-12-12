/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.util

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast

/** miuix-blur / miuix-glass / 液态玻璃依赖 RuntimeShader（Android 13+）；更低版本一律走纯色，不传 backdrop。 */
@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
val advancedMaterialSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
