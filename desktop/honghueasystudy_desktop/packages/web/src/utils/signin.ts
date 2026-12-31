import type { SigninActivity } from '@honghu-desktop/app';

/** 签到活动类型的中文名（与主进程 getSignTypeName 保持一致） */
export function activityTypeName(activity: SigninActivity | null | undefined): string {
	if (!activity) return '签到';
	if (activity.typeName) return activity.typeName;
	const info = activity.info || {};
	const otherId = Number(info.otherId ?? activity.otherId);
	if (otherId === 2) return '二维码签到';
	if (otherId === 3) return '手势签到';
	if (otherId === 4) return '位置签到';
	if (otherId === 5) return '签到码签到';
	if (Number(info.ifphoto ?? activity.ifphoto) === 1) return '拍照签到';
	return '普通签到';
}

/** 活动开始时间 HH:mm:ss；没有时间时返回空串 */
export function activityTimeText(time?: number): string {
	if (!time || !Number.isFinite(time)) return '';
	const date = new Date(time);
	const pad = (value: number) => (value < 10 ? `0${value}` : `${value}`);
	return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

/** 课程显示名 */
export function courseTitle(course: { courseName?: string; className?: string; courseId?: string }): string {
	return course.courseName || course.className || `课程 ${course.courseId || ''}`.trim();
}

/** 课程副标题：教师 + 班级 */
export function courseSubtitle(course: { teacher?: string; className?: string; school?: string }): string {
	return [course.teacher, course.className, course.school].filter(Boolean).join(' · ');
}
