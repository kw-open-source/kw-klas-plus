#!/usr/bin/env python3
import glob
import json
import os
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET

if len(sys.argv) < 3 or sys.argv[1] not in {"junit", "xcresult"}:
    sys.exit("Usage: ci-test-summary.py {junit|xcresult} PATH...")
if not os.environ.get("GITHUB_STEP_SUMMARY"):
    sys.exit("GITHUB_STEP_SUMMARY is required")


def cell(value):
    return " ".join(str(value).splitlines()).replace("|", "\\|").replace("<", "&lt;").replace(">", "&gt;")


kind, *patterns = sys.argv[1:]
rows = []
errors = []
if kind == 'xcresult':
    for raw_path in patterns:
        path = Path(raw_path)
        if not path.exists():
            continue
        try:
            result = subprocess.run(
                ['xcrun', 'xcresulttool', 'get', 'test-results', 'tests', '--path', str(path), '--compact'],
                capture_output=True, text=True, timeout=60, check=True,
            )
            nodes = json.loads(result.stdout)['testNodes']
            if not isinstance(nodes, list):
                raise TypeError('testNodes')
        except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError) as error:
            errors.append(f'XCTest 결과를 읽지 못했습니다 ({type(error).__name__}). 실패 아티팩트를 확인하세요.')
        else:
            stack = list(reversed(nodes))
            had_malformed = False
            while stack:
                node = stack.pop()
                if not isinstance(node, dict):
                    had_malformed = True
                    continue
                children = node.get('children')
                if children is None:
                    children = []
                if not isinstance(children, list):
                    had_malformed = True
                    continue
                if node.get('nodeType') == 'Test Case':
                    name = node.get('nodeIdentifier') or node.get('name') or ''
                    outcome = node.get('result') or 'Unknown'
                    rows.append((name, outcome, node.get('durationInSeconds')))
                stack.extend(reversed(children))
            if had_malformed:
                errors.append('XCTest 결과 항목을 읽지 못했습니다.')
else:
    for pattern in patterns:
        for name in sorted(glob.glob(pattern, recursive=True)):
            try:
                root = ET.parse(name).getroot()
                for case in root.iter('testcase'):
                    result = 'Failed' if case.find('failure') is not None or case.find('error') is not None else 'Skipped' if case.find('skipped') is not None else 'Passed'
                    rows.append((f"{case.get('classname', '')}.{case.get('name', '')}".strip('.'), result, case.get('time')))
            except (ET.ParseError, OSError):
                errors.append(f'결과 파일을 읽지 못했습니다: {name}')

with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as summary:
    summary.write(f'\n### {"XCTest" if kind == "xcresult" else "JUnit 테스트"}\n\n')
    if rows:
        summary.write('| 테스트 | 결과 | 시간 |\n| --- | --- | ---: |\n')
        for name, result, duration in rows:
            safe_name = cell(name)
            try:
                seconds = f'{float(duration):.2f}초'
            except (TypeError, ValueError):
                seconds = '—'
            summary.write(f'| {safe_name} | {cell(result)} | {seconds} |\n')
    else:
        summary.write('테스트 결과가 없습니다. 이전 단계 실패 또는 실행 중단 여부를 확인하세요.\n')
    for error in errors:
        summary.write(f'\n{cell(error)}\n')
