"""Compile repository design manuscripts with ReportLab and an embedded Korean font.

Usage: python ops/documents/build-design.py --font C:/Windows/Fonts/malgun.ttf
Optional --application-source <original.pdf> updates only its third page (section 1.1).
Requires reportlab and pypdf. Outputs are under output/pdf, sources stay in docs.
"""
import argparse, html, re, textwrap
from pathlib import Path
from reportlab.lib import colors
from reportlab.lib.enums import TA_CENTER
from reportlab.lib.pagesizes import A4, landscape
from reportlab.lib.styles import ParagraphStyle
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import (BaseDocTemplate, Frame, PageTemplate, Paragraph,
    Spacer, PageBreak, LongTable, TableStyle, Preformatted)
from reportlab.platypus.tableofcontents import TableOfContents
from pypdf import PdfReader, PdfWriter

ROOT=Path(__file__).resolve().parents[2]
GREEN=colors.HexColor('#16724b'); GREY=colors.HexColor('#586b63')
def inline(s):
    s=re.sub(r'\[([^\]]+)\]\(([^)]+)\)',r'\1 (\2)',s)
    s=html.escape(s)
    s=re.sub(r'\*\*(.*?)\*\*',r'<b>\1</b>',s)
    return s.replace('`','')

class DesignDoc(BaseDocTemplate):
    def __init__(self,path,title,pagesize):
        super().__init__(str(path),pagesize=pagesize,leftMargin=42,rightMargin=42,topMargin=40,bottomMargin=38,
            title=title,author='강동규 · 문형주 · 박세웅 · 정유찬')
        self.title_text=title
        self.addPageTemplates(PageTemplate(id='body',frames=[Frame(self.leftMargin,self.bottomMargin,self.width,self.height,id='normal')],onPage=self.decorate))
    def decorate(self,c,d):
        c.setFont('Korean',7);c.setFillColor(GREY)
        c.drawString(self.leftMargin,self.pagesize[1]-24,self.title_text+' | 2026-12-08 편집')
        c.drawRightString(self.pagesize[0]-42,22,str(d.page))
    def afterFlowable(self,f):
        if isinstance(f,Paragraph) and getattr(f,'toc_title',None):
            key=f.toc_key
            self.canv.bookmarkPage(key)
            self.canv.addOutlineEntry(f.toc_title,key,0,False)
            self.notify('TOCEntry',(0,f.toc_title,self.page,key))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--font',type=Path,required=True)
    p.add_argument('--application-source',type=Path)
    args=p.parse_args()
    pdfmetrics.registerFont(TTFont('Korean',str(args.font)))
    pdfmetrics.registerFontFamily('Korean',normal='Korean',bold='Korean',italic='Korean',boldItalic='Korean')
    styles={
      'body':ParagraphStyle('body',fontName='Korean',fontSize=9,leading=14,spaceAfter=7,wordWrap='CJK'),
      'h1':ParagraphStyle('h1',fontName='Korean',fontSize=17,leading=23,spaceAfter=14,textColor=GREEN,keepWithNext=True),
      'h2':ParagraphStyle('h2',fontName='Korean',fontSize=12,leading=17,spaceBefore=12,spaceAfter=8,textColor=GREEN,keepWithNext=True),
      'h3':ParagraphStyle('h3',fontName='Korean',fontSize=10,leading=15,spaceBefore=8,spaceAfter=5,keepWithNext=True),
      'code':ParagraphStyle('code',fontName='Korean',fontSize=7.2,leading=10,spaceAfter=1,wordWrap='CJK'),
    }
    out=ROOT/'output/pdf';out.mkdir(parents=True,exist_ok=True)
    source=ROOT/'docs/physical-design'
    files=sorted(x for x in source.glob('*.md') if re.match(r'^\d\d-',x.name))
    doc=DesignDoc(out/'dan-launch-physical-design.pdf','단국 Launch 물리적 설계서',landscape(A4))
    story=[Spacer(1,85),Paragraph('DANKOOK LAUNCH',styles['h2']),Paragraph('단국 Launch<br/>물리적 설계서',ParagraphStyle('cover',parent=styles['h1'],fontSize=34,leading=48)),
      Spacer(1,28),Paragraph('데이터베이스설계 · 지도교수 나연묵<br/>강동규 · 문형주 · 박세웅 · 정유찬<br/>2026년 12월 8일 | 구현·측정 근거 통합 편집본',styles['body']),
      Spacer(1,18),Paragraph('19개 업무 테이블 · A/B/C/D 원고 취합 · 실제 측정과 계획 가정 구분',styles['body']),PageBreak(),Paragraph('목차',styles['h1'])]
    toc=TableOfContents();toc.levelStyles=[ParagraphStyle('toc',parent=styles['body'],leading=13,spaceAfter=4)]
    story += [toc,PageBreak()]
    combined=['# 단국 Launch 물리적 설계서\n\n데이터베이스설계 / 나연묵 교수 / 강동규·문형주·박세웅·정유찬\n\n편집일: 2026-12-08\n\n## 목차\n']
    combined += [f'- [{x.stem}](#{x.stem})' for x in files]
    for index,file in enumerate(files):
        raw=file.read_text(encoding='utf-8')
        lines=raw.splitlines(); title=next(x.lstrip('# ').strip() for x in lines if x.startswith('# '))
        parts=file.stem.split('-')
        if parts[-1] in ('a','b','c','d'):
            section='.'.join(str(int(x)) for x in parts if x.isdigit())+'.'+parts[-1].upper()
            title=re.sub(r'^\d+(?:\.\d+)*\.?\s*',section+' ',title)
            raw=re.sub(r'^# .*', '# '+title,raw,count=1)
        h=Paragraph(inline(title),styles['h1']);h.toc_title=title;h.toc_key=file.stem
        story += [h,Paragraph('원고: '+file.name,ParagraphStyle('source',parent=styles['code'],textColor=GREY)),Spacer(1,8)]
        combined+=['\n\n<a id="'+file.stem+'"></a>\n\n'+raw]
        code=False;i=1
        while i<len(lines):
            line=lines[i].strip()
            if line.startswith('```'):
                code=not code;i+=1;continue
            if code:
                if line: story.append(Paragraph(inline(lines[i]).replace(' ','&#160;'),styles['code']))
                else: story.append(Spacer(1,4))
                i+=1;continue
            if line.startswith('|'):
                rows=[]
                while i<len(lines) and lines[i].strip().startswith('|'):
                    cells=re.split(r'(?<!\\)\|',lines[i].strip().strip('|'))
                    if not all(re.fullmatch(r'\s*:?-+:?\s*',c) for c in cells): rows.append([c.strip().replace('\\|','|') for c in cells])
                    i+=1
                cols=max(map(len,rows));font=5.4 if cols>12 else 7.6
                st=ParagraphStyle('cell',parent=styles['body'],fontSize=font,leading=font*1.48,spaceAfter=0)
                cells=[[Paragraph(inline(c),st) for c in row]+['']*(cols-len(row)) for row in rows]
                tab=LongTable(cells,colWidths=[doc.width/cols]*cols,repeatRows=1,hAlign='LEFT',splitInRow=1)
                tab.setStyle(TableStyle([('BACKGROUND',(0,0),(-1,0),colors.HexColor('#e3efe8')),('GRID',(0,0),(-1,-1),.35,colors.HexColor('#b6c8be')),('VALIGN',(0,0),(-1,-1),'TOP'),('LEFTPADDING',(0,0),(-1,-1),4),('RIGHTPADDING',(0,0),(-1,-1),4),('TOPPADDING',(0,0),(-1,-1),4),('BOTTOMPADDING',(0,0),(-1,-1),4)]))
                story.extend([tab,Spacer(1,10)]);continue
            if line.startswith('##'):
                level='h2' if line.startswith('## ') else 'h3'
                story.append(Paragraph(inline(line.lstrip('# ')),styles[level]))
            elif line and line!='---':
                story.append(Paragraph(inline(line),styles['body']))
            i+=1
        if index<len(files)-1: story.append(PageBreak())
    (source/'physical-design-complete.md').write_text('\n'.join(combined),encoding='utf-8')
    doc.multiBuild(story)
    print(f'Physical PDF: {len(PdfReader(out/"dan-launch-physical-design.pdf").pages)} pages / {len(files)} source sections')
    if args.application_source:
        update_application(args.application_source,out,styles)

def update_application(original,out,styles):
    # Rebuild the one page rather than cover old text with a white overlay.
    from reportlab.platypus import SimpleDocTemplate
    temp=out/'application-section-page.pdf'
    page=SimpleDocTemplate(str(temp),pagesize=A4,leftMargin=56,rightMargin=56,topMargin=65,bottomMargin=50)
    b=ParagraphStyle('application',parent=styles['body'],fontSize=9,leading=15,spaceAfter=8)
    def para(t): return Paragraph(inline(t),b)
    flow=[Paragraph('1. 개요',styles['h1']),para('단국 Launch는 단국대학교 학생 팀이 디지털 제품, 공연, 출판물, 기타 교내 행사의 제작비를 모으는 목표 달성형 펀딩 서비스다. 회원은 가상 지갑을 충전해 후원하고, 후원 금액과 프로젝트의 혜택 지급 방식에 따라 혜택을 받는다. 모집을 마치면 성공 프로젝트는 수수료를 공제해 대표에게 정산하고, 목표 미달 프로젝트는 유효 후원금을 전액 반환한다.'),
      para('이 문서는 PC 웹의 역할별 메뉴, 주요 화면 흐름, 화면 구성과 동작을 정의한다. 화면 ID UI-01~UI-11은 요구사항명세서 7.2절을 따르고, 기능 요구사항 ID는 6.1절을 참조한다. 같은 ID 아래의 탐색·상세 또는 운영·수입은 각각 하위 화면이다.'),
      para('그림은 Figma로 제작한 UI시안이며, 본문과 그림의 차이는 6장에 정리한다. 화면의 이름, 금액, 코드와 링크는 시연용 데이터다.'),Paragraph('1.1 구현 환경',styles['h2'])]
    rows=[['구분','확정 구현 (2026-12-08)'],['사용자 환경','PC 웹 브라우저, 한국어 UI. 원 시안은 1440px 데스크톱 기준.'],['프론트엔드','React 19.2 · TypeScript 5.9 · Vite 7.2 · Tailwind CSS 4. React Router 7, TanStack Query 5. Node.js ≥22.12.'],['애플리케이션 서버','Java 21 · Spring Boot 3.5.16 · Spring JDBC · Spring Security. 서버 세션·CSRF·현재 팀 권한 및 트랜잭션. HikariCP 최대 10, lock_timeout 5초.'],['데이터베이스','PostgreSQL 16 · UTF8 · Asia/Seoul 기준. 19개 업무 테이블, Flyway 마이그레이션. 금액 BIGINT 원 단위, 수수료 NUMERIC.']]
    cell=ParagraphStyle('appcell',parent=b,fontSize=8,leading=12,spaceAfter=0)
    def make_table(rows,widths):
        t=LongTable([[Paragraph(inline(c),cell) for c in row] for row in rows],colWidths=widths)
        t.setStyle(TableStyle([('BACKGROUND',(0,0),(-1,0),colors.HexColor('#e3efe8')),('GRID',(0,0),(-1,-1),.3,colors.HexColor('#adbbb2')),('VALIGN',(0,0),(-1,-1),'TOP'),('TOPPADDING',(0,0),(-1,-1),4),('BOTTOMPADDING',(0,0),(-1,-1),4)]));return t
    flow +=[make_table(rows,[95,page.width-95]),Paragraph('2. 사용자 역할과 메뉴',styles['h2']),para('회원은 같은 계정으로 후원하거나 개발팀에 참여할 수 있다. 팀 권한은 접속한 회원이 해당 팀의 활동 중인 대표 또는 팀원인지에 따라 결정한다. 서버도 화면과 동일한 기준으로 접근과 변경 권한을 검증한다.')]
    roles=[['사용자','메뉴','주요 권한'],['비회원','회원가입, 로그인','이메일과 비밀번호로 가입하거나 로그인'],['회원·후원자','프로젝트 탐색, 내 후원, 지갑, 로그아웃','프로젝트 조회와 후원, 마감 전 본인 후원 취소, 본인 환불·리워드·거래 내역 조회'],['개발팀 대표·팀원','프로젝트 관리, 팀 관리, 리워드 지급, 정산 내역','소속 팀의 프로젝트 편집·소식 작성, 후원자·정산 내역 조회, 리워드 지급, 팀 탈퇴'],['개발팀 대표','개발팀 메뉴 내 대표 전용 동작','심사 요청, 팀원 추가·내보내기·대표 위임, 출시·공개 등록'],['관리자','프로젝트 심사, 마감·환불·정산, 플랫폼 수입','심사 결정, 처리 현황 조회, 미처리·실패 환불 및 실패한 정산 재실행, 기간별 수입 조회']]
    flow += [make_table(roles,[80,145,page.width-225]),Spacer(1,12),para('후원 확인·결과는 프로젝트 상세에서, 출시·공개 등록은 개발팀 정산 화면에서 진입한다. 자동 모집 시작, 마감 판정, 환불 대상 등록은 시스템이 수행하고 화면에는 상태와 결과를 표시한다.')]
    def foot(c,d):
        c.setFont('Korean',8);c.setFillColor(GREY);c.drawRightString(A4[0]-56,A4[1]-34,'단국 Launch 응용프로그램 설계서 · 1.1 갱신본');c.drawCentredString(A4[0]/2,30,'- 2 -')
    page.build(flow,onFirstPage=foot,onLaterPages=foot)
    replacement=PdfReader(temp)
    if len(replacement.pages)!=1: raise RuntimeError('Replacement must fit the original single page')
    reader=PdfReader(original);writer=PdfWriter()
    for i,p in enumerate(reader.pages): writer.add_page(replacement.pages[0] if i==2 else p)
    writer.add_metadata({'/Title':'단국 Launch 응용프로그램 설계서 - 1.1 구현 환경 갱신','/Author':'강동규 · 문형주 · 박세웅 · 정유찬','/Subject':'2026-12-08; 원본 1.1 페이지 갱신, 나머지 페이지 보존'})
    target=out/'dan-launch-application-design-updated.pdf'
    with target.open('wb') as f: writer.write(f)
    assert len(PdfReader(target).pages)==len(reader.pages)
    temp.unlink()
    print('Application PDF:',len(reader.pages),'pages; original page count preserved')

if __name__=='__main__': main()
