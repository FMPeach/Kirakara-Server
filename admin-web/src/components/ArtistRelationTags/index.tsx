import { StarFilled, UserAddOutlined } from '@ant-design/icons';
import {
  App,
  Button,
  Input,
  Modal,
  Popover,
  Radio,
  Select,
  Space,
  Switch,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useRef, useState } from 'react';
import { BoundedHeading, BoundedText } from '@/components/BoundedText';
import { createPendingArtist, suggestArtists } from '@/features/artists/api';
import type { SubmissionArtistFormRow } from '@/features/submissions/form-model';
import styles from './index.module.css';

const roleOptions = [
  'vocal',
  'character_vocal',
  'voice_actor',
  'vocal_synth',
  'creator',
  'arranger',
  'composer',
  'lyricist',
  'circle',
].map((role) => ({ label: role, value: role }));

const sourceLabels = {
  AUTO: '自动建议',
  USER: '投稿者修正',
  REVIEWER: '审核员修正',
};

interface ArtistOption {
  label: string;
  name: string;
  status: 'ACTIVE' | 'PENDING' | 'DISABLED';
  value: string;
}

interface Props {
  initialOptions: ArtistOption[];
  onChange?: (artists: SubmissionArtistFormRow[]) => void;
  onPrimaryArtistChange: (artistId?: string) => void;
  primaryArtistId?: string;
  readonly?: boolean;
  value?: SubmissionArtistFormRow[];
}

function mergeOptions(...groups: ArtistOption[][]): ArtistOption[] {
  return [...new Map(
    groups.flat().map((option) => [option.value, option]),
  ).values()];
}

export default function ArtistRelationTags({
  initialOptions,
  onChange,
  onPrimaryArtistChange,
  primaryArtistId,
  readonly = false,
  value = [],
}: Props) {
  const { message } = App.useApp();
  const [options, setOptions] = useState(() => initialOptions);
  const [keyword, setKeyword] = useState('');
  const [matching, setMatching] = useState(false);
  const [matchCandidates, setMatchCandidates] = useState<ArtistOption[]>([]);
  const [matchKeyword, setMatchKeyword] = useState('');
  const [matchOpen, setMatchOpen] = useState(false);
  const [newArtist, setNewArtist] = useState(false);
  const [pendingArtistId, setPendingArtistId] = useState<string>();
  const [pendingDisplay, setPendingDisplay] = useState(true);
  const [savingPending, setSavingPending] = useState(false);
  const requestSequence = useRef(0);

  useEffect(() => {
    setOptions((current) => mergeOptions(initialOptions, current));
  }, [initialOptions]);

  const artistName = (artistId?: string) => (
    options.find((option) => option.value === artistId)?.name
    ?? (artistId ? `歌手 #${artistId}` : '未选择歌手')
  );

  const artistStatus = (artistId?: string) =>
    options.find((option) => option.value === artistId)?.status;

  const updateRelation = (
    index: number,
    patch: Partial<SubmissionArtistFormRow>,
  ) => {
    onChange?.(value.map((relation, current) => current === index
      ? {
          ...relation,
          ...patch,
          matchSource: 'USER',
          matchScore: undefined,
        }
      : relation));
  };

  const removeRelation = (index: number) => {
    const removed = value[index];
    const next = value.filter((_, current) => current !== index);
    onChange?.(next);
    if (removed.artistId === primaryArtistId) {
      onPrimaryArtistChange(next.find((relation) => relation.artistId)?.artistId);
    }
  };

  const addArtist = (artistId: string, display: boolean) => {
    if (value.some((relation) => relation.artistId === artistId)) {
      return;
    }
    const next = [
      ...value,
      {
        artistId,
        role: 'vocal',
        display,
        matchSource: 'USER' as const,
      },
    ];
    onChange?.(next);
    if (!primaryArtistId) {
      onPrimaryArtistChange(artistId);
    }
  };

  const normalized = (text: string) => text
    .normalize('NFKC')
    .trim()
    .toLocaleLowerCase()
    .replace(/\s+/g, ' ');

  const closeMatchDialog = () => {
    setMatchOpen(false);
    setMatchCandidates([]);
    setNewArtist(false);
    setPendingArtistId(undefined);
  };

  const matchArtist = async (rawKeyword: string) => {
    const nextKeyword = rawKeyword.trim();
    if (!nextKeyword) {
      return;
    }
    const sequence = ++requestSequence.current;
    setMatching(true);
    try {
      const artists = (await suggestArtists(nextKeyword, 20))
        .filter((artist) => artist.status === 'ACTIVE');
      if (sequence !== requestSequence.current) {
        return;
      }
      const next = artists.map((artist) => ({
        label: `${artist.name} · ${artist.type}`,
        name: artist.name,
        status: 'ACTIVE' as const,
        value: artist.id,
      }));
      setOptions((current) => mergeOptions(initialOptions, current, next));
      const exact = artists.find((artist) => (
        normalized(artist.name) === normalized(nextKeyword)
        || normalized(artist.matchedText) === normalized(nextKeyword)
      ));
      if (exact && value.some((relation) => relation.artistId === exact.id)) {
        message.info('该歌手已经关联');
        return;
      }
      const available = next.filter((option) =>
        !value.some((relation) => relation.artistId === option.value));
      if (available.length === 0) {
        setMatchKeyword(nextKeyword);
        setMatchCandidates([]);
        setPendingArtistId(undefined);
        setPendingDisplay(true);
        setNewArtist(true);
        setMatchOpen(true);
        return;
      }
      setMatchKeyword(nextKeyword);
      setMatchCandidates(available);
      setPendingArtistId(
        exact && available.some((option) => option.value === exact.id)
          ? exact.id
          : available.length === 1 ? available[0].value : undefined,
      );
      setPendingDisplay(true);
      setNewArtist(false);
      setMatchOpen(true);
    } catch {
      message.error('匹配歌手失败');
    } finally {
      if (sequence === requestSequence.current) {
        setMatching(false);
      }
    }
  };

  return (
    <div className={styles.editor}>
      <Space className={styles.tags} size={[6, 6]} wrap>
        {value.length === 0 && (
          <Typography.Text className={styles.empty} type="secondary">
            尚未关联歌手
          </Typography.Text>
        )}
        {value.map((relation, index) => {
          const isPrimary = relation.artistId === primaryArtistId;
          const name = artistName(relation.artistId);
          const pending = artistStatus(relation.artistId) === 'PENDING';
          const disabled = artistStatus(relation.artistId) === 'DISABLED';
          const tag = (
            <Tag
              className={styles.tag}
              closable={!readonly}
              color={disabled
                ? 'error'
                : pending
                ? 'gold'
                : isPrimary ? 'blue' : relation.display === false ? 'default' : 'processing'}
              onClose={(event) => {
                event.preventDefault();
                removeRelation(index);
              }}
            >
              {isPrimary && <StarFilled />}
              <span
                className={styles.tagText}
                title={`${name}${pending ? '（待审核）' : disabled ? '（不可用）' : ''}`}
              >
                {name}{pending ? '（待审核）' : disabled ? '（不可用）' : ''}
              </span>
            </Tag>
          );
          if (readonly) {
            return <span key={`${relation.artistId}:${index}`}>{tag}</span>;
          }
          return (
            <Popover
              key={`${relation.artistId}:${index}`}
              placement="bottomLeft"
              trigger="click"
              title={<BoundedText strong value={name} />}
              content={(
                <Space className={styles.settings} orientation="vertical" size={12}>
                  <div>
                    <Typography.Text className={styles.settingLabel}>关联角色</Typography.Text>
                    <Select
                      options={roleOptions}
                      showSearch
                      style={{ width: '100%' }}
                      value={relation.role}
                      onChange={(role) => updateRelation(index, { role })}
                    />
                  </div>
                  <Space style={{ justifyContent: 'space-between', width: '100%' }}>
                    <Typography.Text>在歌曲页公开显示</Typography.Text>
                    <Switch
                      checked={relation.display !== false}
                      onChange={(display) => updateRelation(index, { display })}
                    />
                  </Space>
                  <Button
                    block
                    icon={<StarFilled />}
                    type={isPrimary ? 'primary' : 'default'}
                    onClick={() => onPrimaryArtistChange(relation.artistId)}
                  >
                    {isPrimary ? '当前主歌手' : '设为主歌手'}
                  </Button>
                  <Typography.Text type="secondary">
                    来源：{sourceLabels[relation.matchSource ?? 'USER']}
                  </Typography.Text>
                </Space>
              )}
            >
              {tag}
            </Popover>
          );
        })}
      </Space>
      {!readonly && (
        <Input.Search
          className={styles.picker}
          allowClear
          enterButton="匹配"
          loading={matching}
          placeholder="输入歌手，按 Enter 匹配"
          prefix={<UserAddOutlined />}
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          onSearch={(searchValue) => void matchArtist(searchValue)}
        />
      )}
      <Modal
        cancelText="取消"
        confirmLoading={savingPending}
        destroyOnHidden
        okButtonProps={{ disabled: !newArtist && !pendingArtistId }}
        okText="添加关联"
        open={matchOpen}
        title={(
          <BoundedHeading value={newArtist ? '新建待审核歌手' : `匹配“${matchKeyword}”`} />
        )}
        onCancel={closeMatchDialog}
        onOk={async () => {
          if (newArtist) {
            setSavingPending(true);
            try {
              const created = await createPendingArtist(matchKeyword);
              const option: ArtistOption = {
                label: `${created.artist.name} · ${created.artist.type}`,
                name: created.artist.name,
                status: created.artist.status === 'PENDING' ? 'PENDING' : 'ACTIVE',
                value: created.artist.id,
              };
              setOptions((current) => mergeOptions(initialOptions, current, [option]));
              addArtist(option.value, pendingDisplay);
              message.success(option.status === 'PENDING'
                ? '已创建待审核歌手并关联'
                : '已关联现有歌手');
            } catch {
              message.error('创建待审核歌手失败');
              return;
            } finally {
              setSavingPending(false);
            }
          } else {
            if (!pendingArtistId) {
              return;
            }
            addArtist(pendingArtistId, pendingDisplay);
          }
          setKeyword('');
          closeMatchDialog();
        }}
      >
        <Space className={styles.matchDialog} orientation="vertical" size={16}>
          {newArtist ? (
            <Space className={styles.displayChoice}>
              <Typography.Text>歌手名称</Typography.Text>
              <BoundedText strong value={matchKeyword} />
            </Space>
          ) : (
            <Radio.Group
              className={styles.candidates}
              value={pendingArtistId}
              onChange={(event) => setPendingArtistId(event.target.value)}
            >
              <Space orientation="vertical" size={4}>
                {matchCandidates.map((candidate) => (
                  <Radio className={styles.candidate} key={candidate.value} value={candidate.value}>
                    {candidate.label}
                  </Radio>
                ))}
              </Space>
            </Radio.Group>
          )}
          <Space className={styles.displayChoice}>
            <Typography.Text>在歌曲页外显</Typography.Text>
            <Switch checked={pendingDisplay} onChange={setPendingDisplay} />
          </Space>
        </Space>
      </Modal>
    </div>
  );
}
