import dayjs from 'dayjs';
import utc from 'dayjs/plugin/utc';
import timezone from 'dayjs/plugin/timezone';
dayjs.extend(utc);
dayjs.extend(timezone);
export const labels: Record<string, Record<string, string>> = {
  projectStatus: {
    DRAFT: '작성 중',
    IN_REVIEW: '심사 중',
    REJECTED: '반려',
    APPROVED: '시작 대기',
    ONGOING: '모집 중',
    SUCCEEDED: '펀딩 성공',
    FAILED: '펀딩 실패',
    RELEASED: '출시·공개 완료',
  },
  category: {
    DIGITAL: '디지털 제품',
    PERFORMANCE: '공연',
    PUBLICATION: '출판',
    EVENT: '기타 행사',
  },
  policy: { CUMULATIVE: '누적형', SINGLE: '택1형' },
  pledgeStatus: { PAID: '후원 완료', CANCELED: '취소', REFUNDED: '환불' },
  transferType: {
    CHARGE: '충전',
    PLEDGE: '후원',
    REG_FEE: '등록비',
    REFUND: '반환',
    FEE: '성공 수수료',
    PAYOUT: '정산 지급',
  },
  refundStatus: { PENDING: '처리 대기', DONE: '완료', FAILED: '실패' },
  refundReason: {
    CANCEL: '후원 취소',
    FUNDING_FAILED: '목표 미달',
    REVIEW_REJECTED: '심사 반려',
  },
  settlementStatus: {
    PENDING: '지급 대기',
    PAID: '지급 완료',
    FAILED: '지급 실패',
  },
  deliveryStatus: {
    '(null)': '미지급',
    SENT: '발송',
    DIRECT_DONE: '외부 지급 완료',
    FAILED: '발송 실패',
  },
  decision: { APPROVED: '승인', REVISION: '보완 요청', REJECTED: '반려' },
  jobType: { CLOSE: '마감', REFUND: '환불', SETTLE: '정산' },
  jobStatus: { RUNNING: '실행 중', DONE: '완료', PARTIAL_FAIL: '일부 실패' },
  teamRole: { LEADER: '대표', MEMBER: '팀원' },
};
export function label(group: string, code: string | null) {
  return labels[group]?.[code ?? '(null)'] ?? code ?? '미지급';
}
export function won(n: number) {
  return `${n.toLocaleString('ko-KR')}원`;
}
export function dt(iso: string) {
  return dayjs(iso).tz('Asia/Seoul').format('YYYY.MM.DD HH:mm');
}
export function date(iso: string) {
  return dayjs(iso).format('YYYY.MM.DD');
}
export function percent(part: number, whole: number) {
  return whole > 0 ? Math.floor((part / whole) * 100) : 0;
}
export function remaining(endIso: string) {
  const h = dayjs(endIso).diff(dayjs(), 'hour');
  return dayjs(endIso).isAfter(dayjs())
    ? h < 1
      ? '1시간 미만 남음'
      : `${Math.floor(h / 24)}일 ${h % 24}시간 남음`
    : '마감';
}
