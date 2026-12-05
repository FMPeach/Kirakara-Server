// @ts-nocheck
// Derived from the Kirakara Player main branch (baseline 1711372).
import { getLine2Y } from './config';

// 显式分页歌词：解析时生成换组时间表，DOM 按同一时间表取行。
const EXIT_BUF = 2;
const WALK_PROTECT = 1;
const PROTECT_MIN_MARGIN = 2.5;
const EMPTY = Object.freeze([]);

// 在歌词转义前识别分页前缀。分页标记前只允许时间戳与有效角色标签。
function pagePrefix(line) {
    let cursor = 0;
    while (cursor < line.length) {
        const rest = line.slice(cursor);
        const marker = /^【>([^】]*)】/.exec(rest);
        if (marker) return { start: cursor, end: cursor + marker[0].length, alignment: marker[1] };
        const time = /^\[\d+:\d+(?:[:.]\d+)?\]/.exec(rest);
        if (time) { cursor += time[0].length; continue; }
        const role = /^【@([^】]+)】/.exec(rest);
        if (role && role[1].split('+').some(name => name.trim())) {
            cursor += role[0].length;
            continue;
        }
        break;
    }
    return null;
}

function readPages(raw) {
    const lines = raw.split('\n').map(line => line.trim()).filter(Boolean);
    const pages = [];
    const pageAtSource = [];
    let current = -1;
    for (let i = 0; i < lines.length; i++) {
        const marker = pagePrefix(lines[i]);
        if (marker) {
            current = pages.length;
            const alignment = marker.alignment;
            pages.push({ alignment, sourceLine: i + 1 });
            // 标记独占一行时也保留该逻辑行索引；同行歌词归入新页。
            lines[i] = (lines[i].slice(0, marker.start) + lines[i].slice(marker.end)).trim();
        }
        pageAtSource[i] = current;
    }
    return { lines, pages, pageAtSource, requested: pages.length > 0 };
}

function metadata(lyrics, value) {
    Object.defineProperty(lyrics, 'paging', { value, configurable: true });
}

// 下一页为三行时，上方腾出的旧行也属于上组：4 → 3 是 3+1 退场、2+1 入场。
function splitForCount(count) {
    return count === 1 ? 4 : count === 4 ? 2 : 3;
}

function pageSplit(page) {
    return page.overflow && (page.lines.length === 2 || page.singleTop) ? 3 : splitForCount(page.lines.length);
}

function transitionSplit(from, to) {
    if (from && to && to.lines.length === 4 && (from.lines.length === 2 || from.lines.length === 3)) return 3;
    return pageSplit(to || from);
}

function partition(lines, split) {
    return [
        lines.filter(line => line.displayRow < split),
        lines.filter(line => line.displayRow >= split),
    ].filter(group => group.length);
}

function applyPages(lyrics, plan, parsedSources, entryBuf, config) {
    if (!plan.requested) return lyrics;
    const sourcePages = plan.pages.map((page, index) => ({ ...page, sourcePage: index, lines: [] }));
    const leading = { alignment: '', sourcePage: -1, lines: [] };
    for (let i = 0; i < lyrics.length; i++) {
        const page = sourcePages[plan.pageAtSource[parsedSources[i]]] || leading;
        page.lines.push(lyrics[i]);
        page.nextLine = lyrics[i + 1];
    }
    if (leading.lines.length) sourcePages.unshift(leading);

    const pages = [];
    for (const source of sourcePages) {
        const count = source.alignment.length;
        const covered = /^[LRC]{1,4}$/.test(source.alignment) && source.lines.length >= count ? count : 0;
        if (covered) {
            pages.push({
                sourcePage: source.sourcePage,
                alignment: source.alignment,
                lines: source.lines.slice(0, covered),
                index: pages.length,
            });
        }
        // 错误或过短的声明只影响本段；多余歌词回退到原有双槽序列。
        for (let i = covered; i < source.lines.length;) {
            let end = i + 1;
            if (end < source.lines.length && source.lines[end].paragraph === source.lines[i].paragraph) end++;
            const lines = source.lines.slice(i, end);
            const centered = lines.length === 1 && end === source.lines.length
                && source.sourcePage < plan.pages.length - 1 && source.nextLine
                && lines[0].paragraph === source.nextLine.paragraph;
            pages.push({
                sourcePage: source.sourcePage,
                alignment: lines.length === 1 ? (centered ? 'C' : 'L') : 'LR',
                lines,
                index: pages.length,
                overflow: true,
                singleTop: lines.length === 1 && !centered,
            });
            i = end;
        }
    }
    if (!pages.length) {
        metadata(lyrics, { enabled: false });
        return lyrics;
    }

    for (const page of pages) {
        page.lines.forEach((line, index) => {
            line.pageIndex = page.index;
            line.pageLineIndex = index;
            line.displayRow = (page.singleTop ? 2 : 4 - page.lines.length) + index;
            line.alignment = page.alignment[index];
        });
    }

    const groups = [];
    // 入场组与退场组可以不同，字符自身时间戳保持原值。
    for (let i = 0; i < pages.length; i++) {
        const page = pages[i];
        const next = pages[i + 1];
        const split = transitionSplit(page, next);
        for (const members of partition(page.lines, split)) {
            const end = Math.max(...members.map(line => line.endTime));
            const exit = end + EXIT_BUF;
            const group = { id: groups.length, pageIndex: i, lines: members, end, exit, replaced: false };
            groups.push(group);
            for (const line of members) {
                line.displayGroup = group.id;
                line.displayEndTime = exit;
                line.groupEndTime = end;
                line.fadeOutParagraph = members.some(member => member.isLastInParagraph);
            }
        }
    }

    const available = [null, null, null, null];
    let previousPage = null;
    for (const page of pages) {
        const split = transitionSplit(previousPage, page);
        const incoming = partition(page.lines, split);
        const entries = [];
        let previousEntry = null;
        for (const members of incoming) {
            const first = members[0];
            const firstStart = Math.min(...members.map(line => line.startTime));
            const isHead = first.displayRow < split;
            const rows = isHead ? available.slice(0, split) : available.slice(split);
            const blockers = [...new Set(rows.filter(Boolean))];
            let desired = firstStart - entryBuf;
            let release = -1;
            for (const group of blockers) {
                const sameParagraph = group.lines[group.lines.length - 1].paragraph === first.paragraph;
                if (group.replaced || !sameParagraph) {
                    release = Math.max(release, group.exit);
                    continue;
                }
                let ready = group.end;
                if (desired > group.end + EXIT_BUF) {
                    ready = group.end + EXIT_BUF;
                    desired = ready;
                }
                if (config?.indicatorEnabled && firstStart >= ready + WALK_PROTECT + PROTECT_MIN_MARGIN) {
                    ready = Math.min(group.end + EXIT_BUF, ready + WALK_PROTECT);
                }
                release = Math.max(release, ready);
            }
            let entry = Math.max(0, desired, release);
            if (previousEntry !== null && release < previousEntry) entry = previousEntry;
            entries.push({ members, entry });
            previousEntry = entry;
            for (const group of blockers) {
                if (group.replaced) continue;
                group.exit = Math.min(group.exit, entry);
                group.replaced = true;
                for (const line of group.lines) line.displayEndTime = group.exit;
            }
        }
        for (const { members, entry } of entries) {
            for (const line of members) line.entryTime = entry;
        }
        // 整页入场时间算完后再更新占位，退场按预先计算的组释放。
        for (const line of page.lines) available[line.displayRow] = groups[line.displayGroup];
        previousPage = page;
    }

    const firstPageInParagraph = new Map();
    for (const line of lyrics) {
        if (line.lineInParagraph === 0) firstPageInParagraph.set(line.paragraph, line.pageIndex);
    }
    for (const line of lyrics) {
        line.fadeInParagraph = line.pageIndex === firstPageInParagraph.get(line.paragraph);
    }

    // 预编译可见行快照，播放、重唱与任意 seek 都只需二分查找。
    const events = [];
    for (const line of lyrics) {
        if (line.displayEndTime <= line.entryTime) continue;
        events.push({ time: line.entryTime, enter: true, line });
        events.push({ time: line.displayEndTime, enter: false, line });
    }
    events.sort((a, b) => a.time - b.time || Number(a.enter) - Number(b.enter));
    const frames = [];
    const rows = [null, null, null, null];
    for (let i = 0; i < events.length;) {
        const time = events[i].time;
        do {
            const { line, enter } = events[i++];
            if (enter) rows[line.displayRow] = line;
            else if (rows[line.displayRow] === line) rows[line.displayRow] = null;
        } while (i < events.length && events[i].time === time);
        frames.push({ time, lines: rows.filter(Boolean) });
    }
    const maxRows = Math.max(...pages.map(page => page.singleTop ? 2 : page.lines.length));
    metadata(lyrics, { enabled: true, maxRows, pages, groups, frames });
    return lyrics;
}

function visibleLines(lyrics, time, entryBuf) {
    if (lyrics.paging?.enabled) {
        const frames = lyrics.paging.frames;
        let lo = 0;
        let hi = frames.length;
        while (lo < hi) {
            const mid = (lo + hi) >>> 1;
            if (frames[mid].time <= time) lo = mid + 1;
            else hi = mid;
        }
        return lo ? frames[lo - 1].lines : EMPTY;
    }
    const slots = [null, null];
    const paragraphs = [-1, -1];
    const walking = [false, false];
    for (const line of lyrics) {
        if (time < (line.entryTime ?? line.startTime - entryBuf) || time > line.endTime + EXIT_BUF) continue;
        const row = line.lineInParagraph % 2;
        if (line.paragraph !== paragraphs[row] || !walking[row]) {
            slots[row] = line;
            paragraphs[row] = line.paragraph;
            walking[row] = time < (line.walkDoneTime ?? line.endTime);
        }
    }
    return slots.filter(Boolean);
}

function rowY(config, row) {
    const bottom = getLine2Y(config);
    return bottom - (3 - row) * (bottom - config.line1Y);
}

function position(line, config) {
    const paged = line.displayRow !== undefined;
    const align = paged ? line.alignment : (line.lineInParagraph % 2 ? 'R' : 'L');
    if (paged) {
        const x = align === 'L' ? config.line1X : align === 'R' ? 1280 - config.line2Right : 640;
        return { x, y: rowY(config, line.displayRow), align };
    }
    const bottom = getLine2Y(config);
    const y = align === 'R' ? bottom : config.line1Y;
    const right = 1280 - config.line2Right;
    const x = align === 'L' ? config.line1X : align === 'R' ? right : (config.line1X + right) / 2;
    return { x, y, align };
}

function opacity(line, time, config) {
    if (!line || !config.fadeEnabled) return 1;
    const paged = line.displayRow !== undefined;
    const dur = (config.fadeDurationMs || 666) / 1000;
    const entry = line.entryTime ?? line.startTime - 2;
    const exit = paged ? line.displayEndTime : line.endTime + EXIT_BUF;
    const fadeIn = !config.fadeParagraphOnly || (paged ? line.fadeInParagraph : line.isFirstInParagraph);
    const fadeOut = !config.fadeParagraphOnly || (paged ? line.fadeOutParagraph : line.isLastInParagraph);
    let alpha = 1;
    if (fadeIn && time < entry + dur) alpha = Math.max(0, (time - entry) / dur);
    const outDuration = paged ? Math.min(dur, exit - line.groupEndTime) : dur;
    if (fadeOut && outDuration > 0 && time > exit - outDuration) {
        alpha = Math.min(alpha, Math.max(0, (exit - time) / outDuration));
    }
    return Math.max(0, Math.min(1, alpha));
}

export { applyPages, opacity, pagePrefix, position, readPages, rowY, visibleLines };
