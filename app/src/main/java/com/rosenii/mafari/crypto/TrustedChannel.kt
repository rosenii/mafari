/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.crypto

/**
 * 已移除：原来的页面对象 `MafariTrusted`（WebMessageListener）。
 *
 * 它向每个网页的每个框架暴露了一个只有 Mafari 才有的全局对象，名字本身就是识别 Mafari 用户的稳定特征，
 * 与指纹保护的目标矛盾；它承载的两个操作也都不需要页面参与：
 * - `fp.stats`（读取次数统计）：改为注入脚本经 document-start 取走的 console.log 单向上报，
 *   原生在 onConsoleMessage 里按随机口令识别并吞掉（见 `AdBlock.consumeFingerprintReport`）；
 * - `fp.exempt.request`（页面请求豁免）：删除。没有任何站点会调用一个只存在于 Mafari 里的私有 API，
 *   它只给页面多了一个「无用户手势就弹确认框」的入口；豁免只能由用户在指纹保护设置里主动添加。
 *
 * 保留这个空对象只是为了让旧文档与 KDoc 里的引用可解析。
 */
object TrustedChannel
