import type { ProjectFormData } from './api';
export const formLabels: Record<keyof ProjectFormData, string> = {
  name: '프로젝트 이름',
  tagline: '한 줄 소개',
  category: '분류',
  imageUrl: '대표 이미지 URL',
  videoUrl: '소개 영상 URL',
  demoUrl: '체험판 URL (선택)',
  problemDescription: '문제와 해결',
  progressStage: '현재 진행 단계',
  goalAmount: '목표 금액 (원)',
  startAt: '모집 시작',
  endAt: '모집 종료',
  releaseDueDate: '출시·공개 예정일',
  benefitPolicy: '혜택 지급 방식',
};
export const categories = [
  ['DIGITAL', '디지털'],
  ['PERFORMANCE', '공연'],
  ['PUBLICATION', '출판'],
  ['EVENT', '행사'],
];
export function initialProject(): ProjectFormData {
  const start = new Date(Date.now() + 86400000),
    end = new Date(Date.now() + 86400000 * 15);
  return {
    name: '',
    tagline: '',
    category: 'DIGITAL',
    imageUrl: '',
    videoUrl: '',
    demoUrl: null,
    problemDescription: '',
    progressStage: '',
    goalAmount: 10000,
    startAt: start.toISOString(),
    endAt: end.toISOString(),
    releaseDueDate: new Date(Date.now() + 86400000 * 30)
      .toISOString()
      .slice(0, 10),
    benefitPolicy: 'CUMULATIVE',
  };
}
