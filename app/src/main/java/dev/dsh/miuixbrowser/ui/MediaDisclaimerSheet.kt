/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ui

import androidx.compose.runtime.Composable
import dev.dsh.miuixbrowser.i18n.tr

/**
 * 「媒体嗅探与播放」使用声明及法律风险告知（全屏）。第一次打开该功能前、以及告知版本升级后必须勾选同意：
 * 嗅探列表、设置页里打开总开关都走这里；确认结果记在 AppSettings.mediaDisclaimerAccepted（带版本号）。
 * [onAccept] 勾选后点「同意并继续」；[onDismiss] 点「不同意」或按返回键（视为未确认）。
 */
@Composable
fun MediaDisclaimerSheet(
    show: Boolean,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    FullScreenConsentDialog(show = show, onDecline = onDismiss) {
        ConsentNoticeContent(
            title = tr("媒体嗅探与播放功能使用声明及法律风险告知"),
            intro = tr("本浏览器的媒体嗅探与播放功能仅作为通用网页技术工具，用于识别、预览和播放用户有权访问的网页媒体资源，不提供、存储、运营或推荐任何影视、音乐等媒体内容或资源库。"),
            itemsHeader = tr("请在使用前阅读以下说明："),
            items = listOf(
                tr("被访问、嗅探、播放的网页及媒体资源均由用户自行选择，用户应确保对相关内容享有合法的访问和使用权限。"),
                tr("用户应遵守相关网站的服务条款、著作权法律法规及其他适用规定。"),
                tr("未经著作权人许可，不得利用本功能下载、复制、录制、传播、分发或商业化使用受著作权保护的影视、音乐及其他作品。"),
                tr("不得利用本功能绕过平台的会员、付费限制、访问控制、数字版权管理（DRM）或其他技术保护措施。"),
                tr("本软件不针对国内主流视频平台提供嗅探功能，不得将本功能用于获取上述平台的受保护内容。"),
                tr("不得利用本功能批量获取、传播或经营未经授权的影视媒体及其他受保护内容。"),
                tr("如发现涉嫌侵权的内容，请停止使用，并通过版权投诉渠道反馈。"),
                tr("浏览器运营方有权根据法律法规及有效版权投诉，对涉嫌侵权的相关功能或内容采取必要的限制措施。"),
            ),
            statementHeader = tr("责任说明知情同意书："),
            statements = listOf(
                tr("用户应对其使用本功能获取、播放、保存或传播内容的行为依法承担相应责任，由此产生的法律后果与本软件及其运营方无关。"),
                tr("本提示不构成对任何侵权行为的授权。"),
            ),
            confirmPrompt = tr("请确认你已阅读并理解上述内容。"),
            checkboxText = tr("我已阅读并同意遵守上述使用规范和法律责任划分。"),
            onAccept = onAccept,
            onDecline = onDismiss,
        )
    }
}
