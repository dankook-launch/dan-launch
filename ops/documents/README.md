# 설계서 편집

`build-design.py`는 `docs/physical-design/NN-*.md`를 파일명 순으로 합치고 한글 폰트를 임베드한 가로 A4 PDF를 만든다. 역할별 절 번호와 목차·북마크·페이지 번호를 붙인다. 원고를 수정한 다음 재생성해야 한다.

```powershell
python ops/documents/build-design.py --font C:/Windows/Fonts/malgun.ttf --application-source '<원본 응용설계서 PDF>'
```

Python 패키지: reportlab, pypdf. `--application-source`는 선택이다. PDF 출력은 `output/pdf/`, 통합 Markdown은 `docs/physical-design/physical-design-complete.md`다. 원본 PDF는 덮어쓰지 않는다. 응용설계서 옵션은 원본의 3번째 페이지가 1.1 구현 환경과 2장 역할 표인 제공된 19쪽 문서를 대상으로 한다.

생성 후 Poppler로 전체 페이지를 렌더링하고 한글·표·잘림·목차를 확인한다. PDF 텍스트 검사만으로 시각 검수를 대체하지 않는다. 2026-12-08 출력 검수와 원본의 나머지 페이지 텍스트 보존 결과는 개발 진행 기록에 남긴다.
