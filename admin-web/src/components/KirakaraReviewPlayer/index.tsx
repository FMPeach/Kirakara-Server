import {
  FullscreenExitOutlined,
  FullscreenOutlined,
  MutedOutlined,
  PauseCircleFilled,
  PlayCircleFilled,
  ReloadOutlined,
  SoundFilled,
} from '@ant-design/icons';
import { ProCard } from '@ant-design/pro-components';
import {
  Alert,
  App,
  Button,
  Empty,
  Segmented,
  Slider,
  Space,
  Tag,
  Typography,
} from 'antd';
import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import type { SubmissionReviewDetailView } from '@/features/reviews/api';
import {
  buildReviewPreviewSources,
  type PreviewAssetOrigin,
  type PreviewAssetType,
} from '@/features/reviews/preview';
import { LyricLine, SongTitleLayer } from '@/features/player/engine/dom-renderer';
import {
  line2Position,
  parseKrlProject,
  selectActiveLines,
  type KrlProject,
} from '@/features/player/project';
import {
  isAdtsAudio,
  isExpectedPlaybackInterruption,
  parseAdtsDuration,
  resolvePreviewDuration,
} from '@/features/player/playback';
import styles from './index.module.css';

interface Props {
  detail: SubmissionReviewDetailView;
}

type AudioTrack = 'vocal' | 'inst';

const originLabels: Record<PreviewAssetOrigin, string> = {
  SUBMISSION: '本次上传',
  CURRENT: '沿用线上',
  PUBLISHED: '发布结果',
};

const assetLabels: Record<PreviewAssetType, string> = {
  video: '背景视频',
  vocal: '原唱',
  inst: '伴奏',
  krl: 'KRL',
  cover: 'Cover',
};

function formatTime(value: number): string {
  const safe = Number.isFinite(value) ? value : 0;
  const sign = safe < -0.0005 ? '-' : '';
  const absolute = Math.abs(safe);
  const minutes = Math.floor(absolute / 60).toString().padStart(2, '0');
  const seconds = Math.floor(absolute % 60).toString().padStart(2, '0');
  return `${sign}${minutes}:${seconds}`;
}

export default function KirakaraReviewPlayer({ detail }: Props) {
  const { message } = App.useApp();
  const sources = useMemo(() => buildReviewPreviewSources(detail), [detail]);
  const [sourceKey, setSourceKey] = useState(sources[0]?.key ?? 'proposed');
  const source = sources.find((item) => item.key === sourceKey) ?? sources[0];
  const [audioTrack, setAudioTrack] = useState<AudioTrack>('vocal');
  const [project, setProject] = useState<KrlProject>();
  const [krlLoading, setKrlLoading] = useState(false);
  const [krlError, setKrlError] = useState<string>();
  const [mediaError, setMediaError] = useState<string>();
  const [time, setTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [audioDurations, setAudioDurations] = useState<Record<string, number>>({});
  const [videoDuration, setVideoDuration] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [volume, setVolume] = useState(1);
  const [muted, setMuted] = useState(false);
  const [scale, setScale] = useState(1);
  const [fullscreen, setFullscreen] = useState(false);
  const [fullscreenControlsVisible, setFullscreenControlsVisible] = useState(true);
  const playerShellRef = useRef<HTMLDivElement>(null);
  const stageShellRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const vocalAudioRef = useRef<HTMLAudioElement>(null);
  const instAudioRef = useRef<HTMLAudioElement>(null);
  const frameRef = useRef<number | undefined>(undefined);
  const playRequestRef = useRef(0);
  const controlsHideTimeoutRef = useRef<number | undefined>(undefined);
  const timeRef = useRef(0);
  const playingRef = useRef(false);
  const audioTrackRef = useRef<AudioTrack>('vocal');
  const initializedTimelineRef = useRef(false);
  const preludeClockRef = useRef({
    active: false,
    originTime: 0,
    originPerformance: 0,
  });

  const video = source?.assets.video;
  const cover = source?.assets.cover;
  const krl = source?.assets.krl;
  const vocal = source?.assets.vocal;
  const inst = source?.assets.inst;
  const audio = audioTrack === 'vocal' ? vocal : inst;
  const audioRequiresProbe = isAdtsAudio(audio?.mimeType, audio?.uri);
  const getAudioElement = useCallback((track: AudioTrack) => (
    track === 'vocal' ? vocalAudioRef.current : instAudioRef.current
  ), []);

  useEffect(() => {
    if (!sources.some((item) => item.key === sourceKey)) {
      setSourceKey(sources[0]?.key ?? 'proposed');
    }
  }, [sourceKey, sources]);

  useEffect(() => {
    if (audioTrack === 'vocal' && !vocal && inst) {
      audioTrackRef.current = 'inst';
      setAudioTrack('inst');
    } else if (audioTrack === 'inst' && !inst && vocal) {
      audioTrackRef.current = 'vocal';
      setAudioTrack('vocal');
    }
  }, [audioTrack, inst, vocal]);

  useEffect(() => {
    audioTrackRef.current = audioTrack;
  }, [audioTrack]);

  useEffect(() => {
    timeRef.current = time;
  }, [time]);

  useEffect(() => {
    playingRef.current = playing;
  }, [playing]);

  const pauseMedia = useCallback(() => {
    playRequestRef.current += 1;
    preludeClockRef.current.active = false;
    vocalAudioRef.current?.pause();
    instAudioRef.current?.pause();
    videoRef.current?.pause();
  }, []);

  const stop = useCallback(() => {
    pauseMedia();
    setPlaying(false);
  }, [pauseMedia]);

  useEffect(() => {
    stop();
    setDuration(0);
    setAudioDurations({});
    setVideoDuration(0);
    setMediaError(undefined);
  }, [inst?.uri, sourceKey, stop, video?.uri, vocal?.uri]);

  const loadKrl = useCallback(async (signal?: AbortSignal) => {
    if (!krl) {
      setProject(undefined);
      setKrlError('没有可用于预览的 KRL 文件');
      return;
    }
    setKrlLoading(true);
    setKrlError(undefined);
    try {
      const response = await fetch(krl.uri, {
        credentials: 'same-origin',
        signal,
      });
      if (!response.ok) {
        throw new Error(`KRL 读取失败（HTTP ${response.status}）`);
      }
      const parsed = parseKrlProject(await response.text());
      if (parsed.lyrics.length === 0) {
        throw new Error('KRL 中没有可解析的歌词时间轴');
      }
      setProject(parsed);
      setTime((current) => {
        if (!initializedTimelineRef.current) {
          initializedTimelineRef.current = true;
          return parsed.timelineMin;
        }
        return Math.max(parsed.timelineMin, current);
      });
    } catch (error) {
      if ((error as { name?: string }).name === 'AbortError') {
        return;
      }
      setProject(undefined);
      setKrlError(error instanceof Error ? error.message : 'KRL 解析失败');
    } finally {
      if (!signal?.aborted) {
        setKrlLoading(false);
      }
    }
  }, [krl]);

  useEffect(() => {
    const controller = new AbortController();
    void loadKrl(controller.signal);
    return () => controller.abort();
  }, [loadKrl]);

  useEffect(() => {
    const shell = stageShellRef.current;
    if (!shell || typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const update = () => setScale(Math.min(
      shell.clientWidth / 1280,
      shell.clientHeight / 720,
    ));
    update();
    const observer = new ResizeObserver(update);
    observer.observe(shell);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    const updateFullscreen = () => {
      setFullscreen(document.fullscreenElement === playerShellRef.current);
    };
    document.addEventListener('fullscreenchange', updateFullscreen);
    updateFullscreen();
    return () => document.removeEventListener('fullscreenchange', updateFullscreen);
  }, []);

  const setMediaTime = useCallback((nextTime: number) => {
    const clamped = Math.max(0, nextTime);
    [vocalAudioRef.current, instAudioRef.current].forEach((audioElement) => {
      if (audioElement && Number.isFinite(audioElement.duration)) {
        audioElement.currentTime = Math.min(clamped, audioElement.duration);
      }
    });
    if (videoRef.current && Number.isFinite(videoRef.current.duration)) {
      videoRef.current.currentTime = Math.min(clamped, videoRef.current.duration);
    }
  }, []);

  const applyDuration = useCallback((nextDuration: number) => {
    setDuration((current) => current === nextDuration ? current : nextDuration);
    if (nextDuration <= 0) {
      return;
    }
    const nextTime = Math.min(timeRef.current, nextDuration);
    if (nextTime !== timeRef.current) {
      timeRef.current = nextTime;
      setTime(nextTime);
    }
    setMediaTime(nextTime);
  }, [setMediaTime]);

  useEffect(() => {
    const controllers: AbortController[] = [];
    ([['vocal', vocal], ['inst', inst]] as const).forEach(([track, asset]) => {
      if (!asset || !isAdtsAudio(asset.mimeType, asset.uri)) {
        return;
      }
      const controller = new AbortController();
      controllers.push(controller);
      void (async () => {
        try {
          const response = await fetch(asset.uri, {
            credentials: 'same-origin',
            signal: controller.signal,
          });
          if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
          }
          const probedDuration = parseAdtsDuration(await response.arrayBuffer());
          if (!controller.signal.aborted) {
            setAudioDurations((current) => ({
              ...current,
              [asset.uri]: probedDuration,
            }));
          }
        } catch (error) {
          if ((error as { name?: string }).name !== 'AbortError') {
            setMediaError(`${assetLabels[track]}音轨实际时长读取失败`);
          }
        }
      })();
    });
    return () => controllers.forEach((controller) => controller.abort());
  }, [inst?.mimeType, inst?.uri, sourceKey, vocal?.mimeType, vocal?.uri]);

  useEffect(() => {
    applyDuration(resolvePreviewDuration({
      audioExpected: Boolean(audio),
      audioRequiresProbe,
      browserAudioDuration: audio ? audioDurations[audio.uri] : undefined,
      probedAudioDuration: audio ? audioDurations[audio.uri] : undefined,
      videoDuration,
    }));
  }, [
    applyDuration,
    audio,
    audioDurations,
    audioRequiresProbe,
    videoDuration,
  ]);

  const playMedia = useCallback(async (startTime: number) => {
    const requestId = playRequestRef.current + 1;
    playRequestRef.current = requestId;
    setMediaTime(startTime);
    const activeAudio = getAudioElement(audioTrackRef.current);
    const master = activeAudio ?? videoRef.current;
    if (!master) {
      setPlaying(false);
      return;
    }
    try {
      await master.play();
      if (requestId !== playRequestRef.current) {
        return;
      }
      if (activeAudio && videoRef.current) {
        void videoRef.current.play().catch(() => undefined);
      }
      setPlaying(true);
    } catch (error) {
      if (isExpectedPlaybackInterruption(error, requestId, playRequestRef.current)) {
        return;
      }
      setPlaying(false);
      setMediaError(activeAudio ? `${assetLabels[audioTrackRef.current]}音轨无法播放` : '背景视频无法播放');
    }
  }, [getAudioElement, setMediaTime]);

  const start = useCallback(() => {
    let startTime = timeRef.current;
    if (duration > 0 && startTime >= duration) {
      startTime = project?.timelineMin ?? 0;
      setTime(startTime);
    }
    if (startTime < 0) {
      pauseMedia();
      preludeClockRef.current = {
        active: true,
        originTime: startTime,
        originPerformance: performance.now(),
      };
      setPlaying(true);
      return;
    }
    void playMedia(startTime);
  }, [duration, pauseMedia, playMedia, project?.timelineMin]);

  const seek = useCallback((nextTime: number) => {
    const minimum = project?.timelineMin ?? 0;
    const maximum = duration || 0;
    const next = Math.max(minimum, Math.min(maximum, nextTime));
    const resume = playingRef.current;
    pauseMedia();
    setTime(next);
    timeRef.current = next;
    if (!resume) {
      setMediaTime(next);
      return;
    }
    if (next < 0) {
      preludeClockRef.current = {
        active: true,
        originTime: next,
        originPerformance: performance.now(),
      };
      setPlaying(true);
    } else {
      void playMedia(next);
    }
  }, [duration, pauseMedia, playMedia, project?.timelineMin, setMediaTime]);

  useEffect(() => {
    if (!playing) {
      if (frameRef.current !== undefined) {
        cancelAnimationFrame(frameRef.current);
      }
      return undefined;
    }
    const tick = () => {
      const prelude = preludeClockRef.current;
      if (prelude.active) {
        const next = prelude.originTime
          + (performance.now() - prelude.originPerformance) / 1000;
        if (next < 0) {
          setTime(next);
        } else {
          prelude.active = false;
          setTime(0);
          void playMedia(0);
        }
      } else {
        const activeAudio = getAudioElement(audioTrackRef.current);
        const master = activeAudio ?? videoRef.current;
        if (master) {
          const next = duration > 0
            ? Math.min(master.currentTime, duration)
            : master.currentTime;
          setTime(next);
          if (
            activeAudio
            && videoRef.current
            && !activeAudio.paused
          ) {
            if (videoRef.current.paused && !document.hidden) {
              videoRef.current.currentTime = next;
              void videoRef.current.play().catch(() => undefined);
            } else if (Math.abs(videoRef.current.currentTime - next) > 0.15) {
              videoRef.current.currentTime = next;
            }
          }
          if (master.ended) {
            setPlaying(false);
            return;
          }
        }
      }
      frameRef.current = requestAnimationFrame(tick);
    };
    frameRef.current = requestAnimationFrame(tick);
    return () => {
      if (frameRef.current !== undefined) {
        cancelAnimationFrame(frameRef.current);
      }
    };
  }, [duration, getAudioElement, playMedia, playing]);

  useEffect(() => () => pauseMedia(), [pauseMedia]);

  useEffect(() => {
    [vocalAudioRef.current, instAudioRef.current].forEach((audioElement) => {
      if (audioElement) {
        audioElement.volume = volume;
        audioElement.muted = muted;
      }
    });
  }, [inst?.uri, muted, vocal?.uri, volume]);

  const activeLines = useMemo(
    () => project ? selectActiveLines(project, time) : {},
    [project, time],
  );
  const timelineMin = project?.timelineMin ?? 0;
  const hasPlayableMedia = Boolean(audio || video);

  const updateAudioDuration = useCallback((track: AudioTrack) => {
    const asset = track === 'vocal' ? vocal : inst;
    if (!asset || isAdtsAudio(asset.mimeType, asset.uri)) {
      return;
    }
    const nextDuration = resolvePreviewDuration({
      audioExpected: true,
      audioRequiresProbe: false,
      browserAudioDuration: getAudioElement(track)?.duration,
    });
    if (nextDuration > 0) {
      setAudioDurations((current) => ({
        ...current,
        [asset.uri]: nextDuration,
      }));
    }
  }, [getAudioElement, inst, vocal]);

  const updateVideoDuration = useCallback(() => {
    setVideoDuration(resolvePreviewDuration({
      audioExpected: false,
      audioRequiresProbe: false,
      videoDuration: videoRef.current?.duration,
    }));
  }, []);

  const switchAudioTrack = useCallback((nextTrack: AudioTrack) => {
    const currentTrack = audioTrackRef.current;
    const nextAsset = nextTrack === 'vocal' ? vocal : inst;
    if (nextTrack === currentTrack || !nextAsset) {
      return;
    }

    const currentAudio = getAudioElement(currentTrack);
    const nextAudio = getAudioElement(nextTrack);
    const currentTime = currentAudio?.currentTime ?? Math.max(0, timeRef.current);
    const authoritativeDuration = audioDurations[nextAsset.uri];
    const handoffTime = authoritativeDuration
      ? Math.min(currentTime, authoritativeDuration)
      : currentTime;
    if (nextAudio && Number.isFinite(nextAudio.duration)) {
      nextAudio.currentTime = Math.min(handoffTime, nextAudio.duration);
      nextAudio.volume = volume;
    }

    const selectTrack = () => {
      audioTrackRef.current = nextTrack;
      setAudioTrack(nextTrack);
    };
    const shouldResume = currentAudio
      ? !currentAudio.paused
      : Boolean(videoRef.current && !videoRef.current.paused);
    const requestId = playRequestRef.current + 1;
    playRequestRef.current = requestId;
    if (!shouldResume || preludeClockRef.current.active || !nextAudio) {
      currentAudio?.pause();
      selectTrack();
      return;
    }

    nextAudio.muted = true;
    void nextAudio.play().then(() => {
      if (requestId !== playRequestRef.current) {
        nextAudio.muted = muted;
        return;
      }
      const latestTime = currentAudio?.currentTime ?? handoffTime;
      const alignedTime = authoritativeDuration
        ? Math.min(latestTime, authoritativeDuration)
        : latestTime;
      if (Math.abs(nextAudio.currentTime - alignedTime) > 0.02) {
        nextAudio.currentTime = Math.min(alignedTime, nextAudio.duration);
      }
      currentAudio?.pause();
      nextAudio.muted = muted;
      selectTrack();
    }).catch((error: unknown) => {
      nextAudio.muted = muted;
      nextAudio.pause();
      if (!isExpectedPlaybackInterruption(error, requestId, playRequestRef.current)) {
        setMediaError(`${assetLabels[nextTrack]}音轨无法播放`);
      }
    });
  }, [audioDurations, getAudioElement, inst, muted, vocal, volume]);

  const toggleFullscreen = useCallback(async () => {
    const isFullscreen = document.fullscreenElement === playerShellRef.current;
    try {
      if (isFullscreen) {
        await document.exitFullscreen();
      } else {
        await playerShellRef.current?.requestFullscreen();
      }
    } catch {
      message.error(isFullscreen ? '无法退出全屏预览' : '无法进入全屏预览');
    }
  }, [message]);

  const togglePlayback = useCallback(() => {
    if (!hasPlayableMedia) {
      return;
    }
    if (playingRef.current) {
      stop();
    } else {
      start();
    }
  }, [hasPlayableMedia, start, stop]);

  const toggleMuted = useCallback(() => {
    setMuted((current) => !current);
  }, []);

  const changeVolume = useCallback((nextVolume: number) => {
    setVolume(nextVolume);
    if (nextVolume > 0) {
      setMuted(false);
    }
  }, []);

  const cancelControlsHide = useCallback(() => {
    if (controlsHideTimeoutRef.current !== undefined) {
      window.clearTimeout(controlsHideTimeoutRef.current);
      controlsHideTimeoutRef.current = undefined;
    }
  }, []);

  const revealFullscreenControls = useCallback(() => {
    cancelControlsHide();
    setFullscreenControlsVisible(true);
    if (fullscreen && playing) {
      controlsHideTimeoutRef.current = window.setTimeout(() => {
        setFullscreenControlsVisible(false);
        controlsHideTimeoutRef.current = undefined;
      }, 2500);
    }
  }, [cancelControlsHide, fullscreen, playing]);

  useEffect(() => {
    if (!fullscreen || !playing) {
      cancelControlsHide();
      setFullscreenControlsVisible(true);
      return undefined;
    }
    revealFullscreenControls();
    return cancelControlsHide;
  }, [cancelControlsHide, fullscreen, playing, revealFullscreenControls]);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.altKey || event.ctrlKey || event.metaKey) {
        return;
      }
      const target = event.target instanceof HTMLElement ? event.target : null;
      const stageHasFocus = target === stageShellRef.current;
      if (
        !stageHasFocus
        && target?.closest('input, textarea, select, button, a, [contenteditable="true"], [role="button"], [role="radio"], [role="slider"]')
      ) {
        return;
      }

      const key = event.key.toLowerCase();
      if ((event.code === 'Space' || key === ' ') && !event.repeat) {
        event.preventDefault();
        togglePlayback();
      } else if (key === 'f' && !event.repeat) {
        event.preventDefault();
        void toggleFullscreen();
      } else if (key === 'm' && !event.repeat) {
        event.preventDefault();
        toggleMuted();
      } else if (event.key === 'ArrowLeft' && duration > 0) {
        event.preventDefault();
        seek(timeRef.current - 5);
      } else if (event.key === 'ArrowRight' && duration > 0) {
        event.preventDefault();
        seek(timeRef.current + 5);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [duration, seek, toggleFullscreen, toggleMuted, togglePlayback]);

  return (
    <ProCard
      title="在线预览"
      variant="outlined"
      extra={sources.length > 1 ? (
        <Segmented
          options={sources.map((item) => ({ label: item.label, value: item.key }))}
          value={source?.key}
          onChange={(value) => setSourceKey(value as ReviewPreviewSourceKey)}
        />
      ) : <Tag color="blue">{source?.label ?? '本次投稿'}</Tag>}
    >
      <Space orientation="vertical" size={12} style={{ width: '100%' }}>
        {krlError && (
          <Alert
            type="error"
            showIcon
            title={krlError}
            action={krl && (
              <Button icon={<ReloadOutlined />} size="small" onClick={() => void loadKrl()}>
                重试
              </Button>
            )}
          />
        )}
        {mediaError && <Alert type="error" showIcon title={mediaError} />}
        {!video && (
          <Alert
            type="warning"
            showIcon
            title={cover ? '缺少背景视频，当前使用 Cover 占位' : '缺少背景视频'}
          />
        )}

        <div
          className={`${styles.playerShell}${fullscreen && !fullscreenControlsVisible ? ` ${styles.fullscreenIdle}` : ''}`}
          ref={playerShellRef}
        >
          <div
            aria-keyshortcuts="Space Enter"
            aria-label={playing ? '暂停预览' : '播放预览'}
            className={styles.stageShell}
            ref={stageShellRef}
            role="button"
            tabIndex={0}
            onClick={togglePlayback}
            onKeyDown={(event) => {
              if (event.key === 'Enter' || event.code === 'Space') {
                event.preventDefault();
                event.stopPropagation();
                togglePlayback();
              }
            }}
            onMouseMove={revealFullscreenControls}
          >
            <div
              className={styles.stage}
              style={{
                backgroundColor: project?.config.bgColor ?? '#000000',
                transform: `translate(-50%, -50%) scale(${scale})`,
              }}
            >
              {cover && !video && (
                <>
                  <img className={styles.coverBlur} alt="" src={cover.uri} />
                  <img className={styles.cover} alt="Cover" src={cover.uri} />
                </>
              )}
              {video && (
                <video
                  className={styles.video}
                  key={video.uri}
                  muted
                  playsInline
                  preload="metadata"
                  ref={videoRef}
                  src={video.uri}
                  onDurationChange={updateVideoDuration}
                  onLoadedMetadata={updateVideoDuration}
                  onError={() => setMediaError('背景视频加载失败')}
                />
              )}
              {project && (
                <>
                  <SongTitleLayer
                    config={project.config}
                    currentTime={time}
                    backgroundImageUrl={project.titleBackgroundUrl}
                  />
                  {time >= 0 && activeLines.line1 && (
                    <div
                      className={styles.lyricLine}
                      style={{ left: project.config.line1X, top: project.config.line1Y }}
                    >
                      <LyricLine
                        line={activeLines.line1}
                        config={project.config}
                        currentTime={time}
                      />
                    </div>
                  )}
                  {time >= 0 && activeLines.line2 && (
                    <div
                      className={styles.lyricLine}
                      style={{
                        right: project.config.line2Right,
                        top: line2Position(project.config),
                      }}
                    >
                      <LyricLine
                        line={activeLines.line2}
                        config={project.config}
                        currentTime={time}
                      />
                    </div>
                  )}
                </>
              )}
              {!hasPlayableMedia && (
                <div className={styles.emptyStage}>
                  <Empty description="没有可播放的音视频资源" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                </div>
              )}
            </div>
          </div>

          {vocal && (
            <audio
              key={vocal.uri}
              data-audio-track="vocal"
              preload="auto"
              ref={vocalAudioRef}
              src={vocal.uri}
              onDurationChange={() => updateAudioDuration('vocal')}
              onLoadedMetadata={() => updateAudioDuration('vocal')}
              onError={() => setMediaError('原唱音轨加载失败')}
            />
          )}
          {inst && (
            <audio
              key={inst.uri}
              data-audio-track="inst"
              preload="auto"
              ref={instAudioRef}
              src={inst.uri}
              onDurationChange={() => updateAudioDuration('inst')}
              onLoadedMetadata={() => updateAudioDuration('inst')}
              onError={() => setMediaError('伴奏音轨加载失败')}
            />
          )}

          <div className={styles.controls}>
            <Button
              aria-keyshortcuts="Space"
              aria-label={playing ? '暂停' : '播放'}
              className={styles.playButton}
              disabled={!hasPlayableMedia}
              icon={playing ? <PauseCircleFilled /> : <PlayCircleFilled />}
              title={playing ? '暂停（空格）' : '播放（空格）'}
              type="text"
              onClick={playing ? stop : start}
            />
            <Typography.Text className={styles.time}>{formatTime(time)}</Typography.Text>
            <Slider
              className={styles.timeline}
              disabled={!hasPlayableMedia || duration <= 0}
              max={duration || 0}
              min={timelineMin}
              step={0.01}
              tooltip={{ formatter: null }}
              value={Math.max(timelineMin, Math.min(duration || 0, time))}
              onChange={seek}
            />
            <Typography.Text className={styles.time}>{formatTime(duration)}</Typography.Text>
            <Button
              aria-label={fullscreen ? '退出全屏' : '全屏预览'}
              className={styles.fullscreenButton}
              icon={fullscreen ? <FullscreenExitOutlined /> : <FullscreenOutlined />}
              title={fullscreen ? '退出全屏（F）' : '全屏预览（F）'}
              type="text"
              aria-keyshortcuts="F"
              onClick={() => void toggleFullscreen()}
            />
          </div>

          <div className={styles.options}>
            <Segmented
              disabled={!vocal && !inst}
              options={[
                { label: '原唱', value: 'vocal', disabled: !vocal },
                { label: '伴奏', value: 'inst', disabled: !inst },
              ]}
              value={audioTrack}
              onChange={(value) => switchAudioTrack(value as AudioTrack)}
            />
            <Space size={8} className={styles.volume}>
              <Button
                aria-keyshortcuts="M"
                aria-label={muted ? '取消静音' : '静音'}
                className={styles.volumeButton}
                icon={muted ? <MutedOutlined /> : <SoundFilled />}
                title={muted ? '取消静音（M）' : '静音（M）'}
                type="text"
                onClick={toggleMuted}
              />
              <Slider
                min={0}
                max={1}
                step={0.01}
                tooltip={{ formatter: null }}
                value={volume}
                onChange={changeVolume}
              />
            </Space>
            <Space size={[4, 4]} wrap className={styles.assetTags}>
              {source && Object.values(source.assets).map((asset) => (
                <Tag key={asset.id} color={asset.origin === 'SUBMISSION' ? 'purple' : 'default'}>
                  {assetLabels[asset.type]} · {originLabels[asset.origin]}
                </Tag>
              ))}
            </Space>
          </div>

          <div
            aria-hidden={!fullscreenControlsVisible}
            className={`${styles.fullscreenControls}${!fullscreenControlsVisible ? ` ${styles.fullscreenControlsHidden}` : ''}`}
            data-testid="fullscreen-controls"
            onBlurCapture={revealFullscreenControls}
            onFocusCapture={cancelControlsHide}
            onMouseMove={revealFullscreenControls}
            onPointerEnter={cancelControlsHide}
            onPointerLeave={revealFullscreenControls}
          >
            <Slider
              className={styles.fullscreenTimeline}
              disabled={!hasPlayableMedia || duration <= 0}
              max={duration || 0}
              min={timelineMin}
              step={0.01}
              tooltip={{ formatter: null }}
              value={Math.max(timelineMin, Math.min(duration || 0, time))}
              onChange={seek}
            />
            <div className={styles.fullscreenControlRow}>
              <Button
                aria-keyshortcuts="Space"
                aria-label={playing ? '暂停' : '播放'}
                className={styles.fullscreenPlayButton}
                disabled={!hasPlayableMedia}
                icon={playing ? <PauseCircleFilled /> : <PlayCircleFilled />}
                title={playing ? '暂停（空格）' : '播放（空格）'}
                type="text"
                onClick={playing ? stop : start}
              />
              <Typography.Text className={styles.fullscreenTime}>
                {formatTime(time)} / {formatTime(duration)}
              </Typography.Text>
              <Segmented
                className={styles.fullscreenTrackControl}
                disabled={!vocal && !inst}
                options={[
                  { label: '原唱', value: 'vocal', disabled: !vocal },
                  { label: '伴奏', value: 'inst', disabled: !inst },
                ]}
                value={audioTrack}
                onChange={(value) => switchAudioTrack(value as AudioTrack)}
              />
              <Space size={8} className={styles.fullscreenVolume}>
                <Button
                  aria-keyshortcuts="M"
                  aria-label={muted ? '取消静音' : '静音'}
                  className={styles.fullscreenVolumeButton}
                  icon={muted ? <MutedOutlined /> : <SoundFilled />}
                  title={muted ? '取消静音（M）' : '静音（M）'}
                  type="text"
                  onClick={toggleMuted}
                />
                <Slider
                  min={0}
                  max={1}
                  step={0.01}
                  tooltip={{ formatter: null }}
                  value={volume}
                  onChange={changeVolume}
                />
              </Space>
              <span className={styles.fullscreenSpacer} />
              <Button
                aria-label="退出全屏"
                aria-keyshortcuts="F"
                className={styles.fullscreenExitButton}
                icon={<FullscreenExitOutlined />}
                title="退出全屏（F）"
                type="text"
                onClick={() => void toggleFullscreen()}
              />
            </div>
          </div>
        </div>
        {krlLoading && <Typography.Text type="secondary">正在读取 KRL…</Typography.Text>}
      </Space>
    </ProCard>
  );
}

type ReviewPreviewSourceKey = ReturnType<typeof buildReviewPreviewSources>[number]['key'];
