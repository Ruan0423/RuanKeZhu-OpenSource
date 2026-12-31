/**
 * 平台浏览器
 *
 * 平台化界面的核心约定：一个刷课平台对应一个独立浏览器实例。
 *  - 首次进入平台时自动创建，命名用平台名，落在根目录，不进入重命名态；
 *  - 只往里面放该平台的登录脚本；
 *  - 旧存档按「课程方案里的平台」或「登录脚本是否全部属于该平台」认领，
 *    保留用户已经填好的账号、选课与定时。
 *
 * 这里不直接操作 Process / 调度器，只负责「找到或创建浏览器」与「过滤平台脚本」。
 */

import { Browser } from '../fs/browser';
import { root } from '../fs/folder';
import { store } from '../store';
import { newBrowser } from './browser';
import { normalizeBrowserScripts, writeBrowserScripts } from './automationScripts';
import { readPlan } from './automationPlan';
import { findStudyPlatform, isScriptOfPlatform, recommendedLoginScript } from '../config/platforms';
import type { RawAutomationScript } from '../components/automation-scripts';

/** 是否已经配置浏览器路径；没有时平台工作页给引导，不弹创建失败 */
export function hasBrowserPath(): boolean {
	return !!store?.render?.setting?.launchOptions?.executablePath;
}

/** 全部浏览器实例（含子文件夹） */
export function allBrowsers(): Browser[] {
	return root().findAll((e) => e.type === 'browser') as Browser[];
}

/**
 * 只取该平台的登录脚本
 *
 * 直接返回 `browser.automationScripts` 里的**原对象**，不再每次归一化：
 * 表单是直接改 `cfg.value` 的，如果这里返回归一化出来的新对象，
 * 用户在输入框里敲的字只会写进副本，存档里永远是旧值。
 * `ensurePlatformBrowser` 已经负责把数组归一化一次。
 */
export function platformScriptsOf(browser: Browser, platformId: string): RawAutomationScript[] {
	return (browser.automationScripts || []).filter((script) =>
		isScriptOfPlatform(String(script?.name || ''), platformId)
	);
}

/**
 * 找该平台已经存在的浏览器
 *
 * 顺序：显式 platformId → 课程方案里的平台 → 登录脚本全部属于该平台。
 * 后两种是旧存档的认领路径，命中后补写 platformId，之后就走第一条。
 */
export function findPlatformBrowser(platformId: string): Browser | undefined {
	const browsers = allBrowsers();

	const explicit = browsers.find((browser) => browser.platformId === platformId);
	if (explicit) return explicit;

	const byPlan = browsers.find((browser) => readPlan(browser).study.course?.platform === platformId);
	if (byPlan) {
		byPlan.platformId = platformId;
		return byPlan;
	}

	const byScripts = browsers.find((browser) => {
		const scripts = normalizeBrowserScripts(browser.automationScripts);
		return scripts.length > 0 && scripts.every((script) => isScriptOfPlatform(String(script?.name || ''), platformId));
	});
	if (byScripts) {
		byScripts.platformId = platformId;
		return byScripts;
	}

	return undefined;
}

/**
 * 确保平台浏览器存在
 *
 * 返回 undefined 只有两种原因：平台 id 不合法，或还没配置浏览器路径。
 * 后者由工作页展示「去软件设置」引导，避免在用户还没准备好环境时弹全局错误。
 */
export function ensurePlatformBrowser(platformId: string): Browser | undefined {
	const platform = findStudyPlatform(platformId);
	if (!platform) return undefined;

	const existing = findPlatformBrowser(platformId);
	if (existing) {
		const scripts = normalizeBrowserScripts(existing.automationScripts);
		/** 认领来的浏览器可能一个本平台脚本都没有（比如只有课程方案），补一个推荐登录方式 */
		if (scripts.some((script) => isScriptOfPlatform(String(script?.name || ''), platformId))) {
			existing.automationScripts = scripts;
		} else {
			const scriptName = recommendedLoginScript(platformId);
			existing.automationScripts = scriptName
				? writeBrowserScripts([{ name: scriptName, values: {} }], scripts)
				: scripts;
		}
		orderPlatformFirst(existing, platformId);
		syncActiveLogin(existing, platformId);
		return existing;
	}

	if (!hasBrowserPath()) return undefined;

	const scriptName = recommendedLoginScript(platformId);
	const automationScripts = scriptName ? writeBrowserScripts([{ name: scriptName, values: {} }]) : [];

	const created = newBrowser({
		name: platform.label,
		automationScripts,
		parentUid: root().uid,
		renaming: false,
		platformId,
		activeLoginScript: scriptName,
		silent: true
	});
	if (created) syncActiveLogin(created, platformId);
	return created;
}

/**
 * 平台脚本放最前面
 *
 * `platformKeyOf` 在没有课程方案时会拿「第一个自动程序的图标」判断平台。
 * 旧存档混装多平台脚本时，如果不重排，可能把学习通实例认成智慧树。
 */
function orderPlatformFirst(browser: Browser, platformId: string) {
	const all = browser.automationScripts || [];
	browser.automationScripts = [
		...all.filter((script) => isScriptOfPlatform(String(script?.name || ''), platformId)),
		...all.filter((script) => !isScriptOfPlatform(String(script?.name || ''), platformId))
	];
}

/**
 * 让 `activeLoginScript` 落在实际存在的平台脚本上
 *
 * 旧存档可能记着已经删掉的脚本名；这时退到第一个平台脚本，再退到推荐登录方式。
 */
function syncActiveLogin(browser: Browser, platformId: string) {
	const scripts = platformScriptsOf(browser, platformId);
	const current = String(browser.activeLoginScript || '');
	browser.activeLoginScript = scripts.some((script) => String(script.name) === current)
		? current
		: String(scripts[0]?.name || recommendedLoginScript(platformId) || '');
}
