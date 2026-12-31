/**
 * 平台目录
 *
 * 「刷课」和「自动签到」都按平台组织入口。这里只放展示信息与平台 ↔ 登录脚本的映射，
 * 不依赖 store / Vue / IPC —— 渲染端、进程启动参数和单元测试都可以直接引用。
 *
 * 脚本名以 `packages/app/src/scripts/automation/wk/*.ts` 的 `name` 为准。
 * 旧存档里用 `aliases` 保存的脚本会在归一化时改成新名字，因此这里只认新名字即可。
 */

export interface StudyPlatform {
	/** 平台标识，与 worker 的 detectCoursePlatform / 课程方案里的 platform 字段一致 */
	id: string;
	label: string;
	description: string;
	/** 平台图标：http(s) 地址用 <img>，其它按 material icon 名渲染 */
	icon: string;
	/** 该平台可用的自动登录脚本名，第一个为推荐登录方式 */
	loginScripts: string[];
}

export interface SigninPlatform {
	id: string;
	label: string;
	description: string;
	icon: string;
	/** 后端是否已经实现；false 时进入「即将支持」占位页 */
	available: boolean;
}

/** 完整支持课程识别与自动刷课的平台 */
export const STUDY_PLATFORMS: StudyPlatform[] = [
	{
		id: 'chaoxing',
		label: '超星学习通',
		description: '课程章节、作业与考试，支持手机号或学校机构登录',
		icon: 'https://www.chaoxing.com/favicon.ico',
		loginScripts: ['超星-手机密码登录', '超星-学校机构登录']
	},
	{
		id: 'zhihuishu',
		label: '智慧树',
		description: '共享课与翻转课，支持手机号或学校登录',
		icon: 'https://www.zhihuishu.com/favicon.ico',
		loginScripts: ['智慧树-手机密码登录', '智慧树-学校登录']
	},
	{
		id: 'zjy',
		label: '职教云',
		description: '职教云课堂与课程学习',
		icon: 'https://zjy2.icve.com.cn/favicon.ico',
		loginScripts: ['职教云-账号密码登录']
	},
	{
		id: 'icve',
		label: '智慧职教',
		description: '智慧职教 MOOC 学院课程学习',
		icon: 'https://mooc.icve.com.cn/favicon.ico',
		loginScripts: ['智慧职教-账号密码登录']
	},
	{
		id: 'chinahrt',
		label: '继续教育在线学习平台',
		description: '专业技术人员继续教育，培训计划与公需课、专业课',
		icon: 'https://gp.chinahrt.com/favicon.ico',
		loginScripts: ['继续教育-账号密码登录']
	}
];

/** 自动签到平台 */
export const SIGNIN_PLATFORMS: SigninPlatform[] = [
	{
		id: 'chaoxing',
		label: '学习通',
		description: '超星学习通签到助手：账号、活动检测与自动签到',
		icon: 'https://www.chaoxing.com/favicon.ico',
		available: true
	},
	{
		id: 'duifene',
		label: '对分易',
		description: '签到码、二维码、定位签到、实时监听与云端挂载',
		icon: 'groups',
		available: true
	},
	{
		id: 'weizhujiao',
		label: '微助教',
		description: '主页链接绑定、GPS 签到、二维码签到、实时监听与云端挂载',
		icon: 'school',
		available: true
	}
];

export function findStudyPlatform(id: string): StudyPlatform | undefined {
	return STUDY_PLATFORMS.find((item) => item.id === id);
}

export function findSigninPlatform(id: string): SigninPlatform | undefined {
	return SIGNIN_PLATFORMS.find((item) => item.id === id);
}

/** 脚本名是否属于该平台（只比声明里的新名字；旧别名在归一化时已经映射） */
export function isScriptOfPlatform(scriptName: string, platformId: string): boolean {
	const platform = findStudyPlatform(platformId);
	if (!platform) return false;
	return platform.loginScripts.includes(scriptName);
}

/** 平台推荐的登录脚本名 */
export function recommendedLoginScript(platformId: string): string | undefined {
	return findStudyPlatform(platformId)?.loginScripts[0];
}
