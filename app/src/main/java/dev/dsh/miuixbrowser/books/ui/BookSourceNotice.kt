/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.books.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import dev.dsh.miuixbrowser.i18n.tr
import dev.dsh.miuixbrowser.ui.ConsentNoticeContent

/**
 * 「书源功能版权及法律风险告知」全屏提示。
 *
 * 打开书架时强制出现，盖住整个书架：不能点遮罩 / 下滑关闭，返回键等同「不同意」（退出书架）。
 * 必须勾选「我已阅读并同意」后才能点「同意并继续」；同意结果记在 AppSettings 里，
 * 告知内容有实质修改时调高 [AppSettings.BOOK_SOURCE_NOTICE_VERSION]，所有用户会再确认一次。
 */
@Composable
fun BookSourceNoticeScreen(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    // 不同意 = 离开书架；不能用返回键绕过
    BackHandler(enabled = true) { onDecline() }

    ConsentNoticeContent(
        title = tr("书源功能版权及法律风险告知"),
        intro = tr("本浏览器支持通用书源及相关网页内容解析功能，仅提供通用技术工具，不提供或运营小说书源资源库。"),
        itemsHeader = tr("请在使用前阅读以下说明："),
        items = listOf(
            tr("书源由用户自行导入、配置和管理，用户应确保书源来源合法，并具有相应内容的访问和使用权限。"),
            tr("用户应遵守相关网站的服务条款、著作权法律法规及其他适用规定。"),
            tr("未经著作权人许可，不得利用本功能抓取、复制、传播、分发或商业化使用受著作权保护的作品。"),
            tr("不得利用本功能绕过正版平台的付费限制、访问控制或其他技术保护措施。"),
            tr("不得利用本功能批量获取、传播或经营未经授权的小说及其他受保护内容。"),
            tr("如发现涉嫌侵权的书源或内容，请停止使用，并通过版权投诉渠道反馈。"),
            tr("浏览器运营方有权根据法律法规及有效版权投诉，对涉嫌侵权的相关功能、书源或内容采取必要的限制措施。"),
        ),
        statementHeader = tr("责任说明知情同意书："),
        statements = listOf(
            tr("用户应对其自行导入的书源、配置的规则以及实际使用行为依法承担相应责任。"),
            tr("本提示不构成对任何侵权行为的授权。"),
        ),
        confirmPrompt = tr("请确认你已阅读并理解上述内容。"),
        checkboxText = tr("我已阅读并同意遵守上述使用规范和法律责任划分。"),
        onAccept = onAccept,
        onDecline = onDecline,
    )
}
