import {
  DeleteOutlined,
  EditOutlined,
  EyeInvisibleOutlined,
  HistoryOutlined,
  RollbackOutlined,
  UndoOutlined,
} from '@ant-design/icons';
import {
  type ActionType,
  PageContainer,
  type ProColumns,
  ProDescriptions,
  ProTable,
} from '@ant-design/pro-components';
import { history, useAccess } from '@umijs/max';
import { App, Button, Drawer, Space, Table, Tag, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import {
  BoundedHeading,
  BoundedText,
  BoundedTextStack,
} from '@/components/BoundedText';
import { apiErrorMessage } from '@/features/api/errors';
import { beginSongEdit } from '@/features/submissions/api';
import {
  activateSongRevision,
  cancelSongDeletion,
  hideSong,
  listSongRevisions,
  listSongs,
  requestSongDeletion,
  restoreSong,
  type SongOptionView,
  type SongRevisionView,
  type SongStatus,
} from '@/features/songs/api';

const statusLabels: Record<SongStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  HIDDEN: '已隐藏',
  DELETED: '已删除',
};

function formatSize(size: number): string {
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)} KiB`;
  }
  if (size < 1024 * 1024 * 1024) {
    return `${(size / 1024 / 1024).toFixed(1)} MiB`;
  }
  return `${(size / 1024 / 1024 / 1024).toFixed(2)} GiB`;
}

function formatRemaining(purgeAfter: string, now: number): string {
  const milliseconds = Math.max(0, Date.parse(purgeAfter) - now);
  if (milliseconds === 0) {
    return '等待清理';
  }
  const totalSeconds = Math.ceil(milliseconds / 1000);
  const days = Math.floor(totalSeconds / 86400);
  const hours = Math.floor((totalSeconds % 86400) / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  if (days > 0) {
    return `${days} 天 ${hours} 小时 ${minutes} 分`;
  }
  if (hours > 0) {
    return `${hours} 小时 ${minutes} 分 ${seconds} 秒`;
  }
  return `${minutes} 分 ${seconds} 秒`;
}

function deletionText(song: SongOptionView, now: number): string | undefined {
  if (!song.deletion) {
    return undefined;
  }
  if (song.deletion.state === 'PENDING') {
    return `${formatRemaining(song.deletion.purgeAfter, now)}后清理媒体`;
  }
  if (song.deletion.state === 'PURGING') {
    return '正在清理媒体';
  }
  if (song.deletion.state === 'FAILED') {
    return '清理失败，后台将自动重试';
  }
  return '媒体已清理';
}

function RevisionDrawer({
  song,
  canAdmin,
  open,
  onClose,
  onChanged,
}: {
  song?: SongOptionView;
  canAdmin: boolean;
  open: boolean;
  onClose: () => void;
  onChanged: () => void;
}) {
  const { message, modal } = App.useApp();
  const [revisions, setRevisions] = useState<SongRevisionView[]>([]);
  const [loading, setLoading] = useState(false);

  const reload = async () => {
    if (!song) {
      return;
    }
    setLoading(true);
    try {
      setRevisions(await listSongRevisions(song.id));
    } catch {
      message.error('媒体 revision 读取失败');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (open && song) {
      void reload();
    }
  }, [open, song?.id]);

  return (
    <Drawer
      width="min(960px, 92vw)"
      open={open}
      onClose={onClose}
      title={<BoundedHeading value={song ? `${song.title} · 媒体 revision` : '媒体 revision'} />}
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        {revisions.map((revision) => (
          <ProDescriptions
            bordered
            column={2}
            key={revision.id}
            title={(
              <Space>
                <span>Revision {revision.revisionNumber}</span>
                <Tag color={revision.current ? 'success' : 'default'}>
                  {revision.current ? '当前使用' : revision.status}
                </Tag>
              </Space>
            )}
            extra={canAdmin && !revision.current ? (
              <Button
                icon={<RollbackOutlined />}
                onClick={() => modal.confirm({
                  title: `切换到 Revision ${revision.revisionNumber}？`,
                  content: '旧 revision 会恢复为当前发布版本；现有 revision 只会退休，不会被删除。',
                  okText: '确认切换',
                  onOk: async () => {
                    if (!song) {
                      return;
                    }
                    await activateSongRevision(song.id, revision.id);
                    await reload();
                    onChanged();
                    message.success('当前媒体 revision 已切换');
                  },
                })}
              >
                切换到此版本
              </Button>
            ) : undefined}
            dataSource={{
              note: revision.note ?? '—',
              creator: revision.createdByName ?? '系统/历史导入',
              source: revision.sourceSubmissionId
                ? `投稿 #${revision.sourceSubmissionId}`
                : '非投稿 revision',
              publishedAt: revision.publishedAt ?? '—',
            }}
            columns={[
              { title: '说明', dataIndex: 'note', ellipsis: true },
              { title: '创建者', dataIndex: 'creator', ellipsis: true },
              { title: '来源', dataIndex: 'source', ellipsis: true },
              { title: '发布时间', dataIndex: 'publishedAt', valueType: 'dateTime' },
              {
                title: '资源与位置',
                dataIndex: 'assets',
                span: 2,
                render: () => (
                  <Table
                    size="small"
                    rowKey="id"
                    pagination={false}
                    scroll={{ x: 725 }}
                    tableLayout="fixed"
                    dataSource={revision.assets}
                    columns={[
                      { title: '角色', dataIndex: 'type', width: 90 },
                      {
                        title: '版本',
                        dataIndex: 'version',
                        width: 75,
                        render: (version) => `v${version}`,
                      },
                      {
                        title: '大小',
                        dataIndex: 'size',
                        width: 105,
                        render: (size) => formatSize(Number(size)),
                      },
                      { title: '状态', dataIndex: 'state', width: 95 },
                      {
                        title: '全部位置',
                        dataIndex: 'locations',
                        width: 360,
                        render: (locations: SongRevisionView['assets'][number]['locations']) => (
                          <Space
                            orientation="vertical"
                            size={2}
                            style={{ minWidth: 0, width: '100%' }}
                          >
                            {locations.map((location) => (
                              <Typography.Text
                                key={location.id}
                                copyable={{ text: location.uri }}
                                delete={!location.enabled}
                                ellipsis={{
                                  tooltip: `${location.provider} · 优先级 ${location.priority} · ${location.uri}`,
                                }}
                                style={{ display: 'block', maxWidth: '100%', width: '100%' }}
                              >
                                {location.provider} · 优先级 {location.priority} · {location.uri}
                              </Typography.Text>
                            ))}
                          </Space>
                        ),
                      },
                    ]}
                  />
                ),
              },
            ]}
          />
        ))}
        {!loading && revisions.length === 0 && (
          <Typography.Text type="secondary">尚无媒体 revision。</Typography.Text>
        )}
        {loading && <Typography.Text type="secondary">正在读取 revision…</Typography.Text>}
      </Space>
    </Drawer>
  );
}

export default function SongsPage() {
  const access = useAccess();
  const { message, modal } = App.useApp();
  const actionRef = useRef<ActionType | undefined>(undefined);
  const [selectedSong, setSelectedSong] = useState<SongOptionView>();
  const [openingSongId, setOpeningSongId] = useState<string>();
  const [now, setNow] = useState(() => Date.now());
  const reload = () => void actionRef.current?.reload();

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  const editSong = async (songId: string) => {
    setOpeningSongId(songId);
    try {
      const detail = await beginSongEdit(songId);
      history.push(`/submissions/${detail.submission.id}`);
    } catch (error) {
      message.error(apiErrorMessage(error, '无法打开歌曲编辑，请重试'));
    } finally {
      setOpeningSongId(undefined);
    }
  };

  const changeVisibility = (
    song: SongOptionView,
    action: 'hide' | 'restore',
  ) => {
    const hiding = action === 'hide';
    modal.confirm({
      title: (
        <BoundedHeading value={hiding ? `隐藏“${song.title}”？` : `恢复“${song.title}”？`} />
      ),
      content: hiding
        ? '歌曲会从下一次静态曲库发布中移除，媒体 revision 不删除。'
        : '歌曲会恢复为已发布状态，并沿用当前媒体 revision。',
      okText: hiding ? '确认隐藏' : '确认恢复',
      onOk: async () => {
        if (hiding) {
          await hideSong(song.id);
        } else {
          await restoreSong(song.id);
        }
        reload();
        message.success(hiding ? '歌曲已隐藏' : '歌曲已恢复');
      },
    });
  };

  const deleteSong = (song: SongOptionView) => {
    modal.confirm({
      title: <BoundedHeading value={`删除“${song.title}”？`} />,
      content: '歌曲会立即退出公开曲库。3 天冷静期内可以撤销；到期后，系统会删除由本站管理的 Bucket 对象或本机文件。',
      okText: '进入删除冷静期',
      okButtonProps: { danger: true },
      onOk: async () => {
        await requestSongDeletion(song.id);
        reload();
        message.success('歌曲已进入 3 天删除冷静期');
      },
    });
  };

  const undoDeleteSong = (song: SongOptionView) => {
    modal.confirm({
      title: <BoundedHeading value={`撤销删除“${song.title}”？`} />,
      content: '歌曲会恢复到删除前的发布或隐藏状态。',
      okText: '撤销删除',
      onOk: async () => {
        await cancelSongDeletion(song.id);
        reload();
        message.success('歌曲删除已撤销');
      },
    });
  };

  const columns: ProColumns<SongOptionView>[] = [
    {
      title: '标题或外显歌手',
      dataIndex: 'title',
      width: 380,
      render: (_, song) => (
        <BoundedTextStack>
          <BoundedText strong value={song.title} />
          <BoundedText type="secondary" value={song.artistLine} />
        </BoundedTextStack>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 160,
      valueEnum: {
        PUBLISHED: { text: '已发布', status: 'Success' },
        HIDDEN: { text: '已隐藏', status: 'Warning' },
        DRAFT: { text: '草稿', status: 'Default' },
        DELETED: { text: '已删除', status: 'Error' },
      },
      render: (_, song) => (
        <BoundedTextStack>
          <Tag color={song.status === 'DELETED' ? 'error' : undefined}>
            {song.status === 'DELETED' && song.deletion?.state === 'PENDING'
              ? '待删除'
              : statusLabels[song.status]}
          </Tag>
          {deletionText(song, now) && (
            <BoundedText
              fontSize={12}
              type="secondary"
              value={deletionText(song, now)}
            />
          )}
        </BoundedTextStack>
      ),
    },
    {
      title: '播放数',
      dataIndex: 'playCount',
      valueType: 'digit',
      search: false,
      width: 110,
    },
    {
      title: '操作',
      valueType: 'option',
      width: access.canAdmin ? 410 : 110,
      render: (_, song) => [
        access.canAdmin && song.status !== 'DELETED' ? (
          <Button
            icon={<EditOutlined />}
            key="edit"
            type="link"
            loading={openingSongId === song.id}
            onClick={() => void editSong(song.id)}
          >
            编辑
          </Button>
        ) : null,
        <Button
          icon={<HistoryOutlined />}
          key="revisions"
          type="link"
          onClick={() => setSelectedSong(song)}
        >
          版本与位置
        </Button>,
        access.canAdmin && song.status === 'PUBLISHED' ? (
          <Button
            danger
            icon={<EyeInvisibleOutlined />}
            key="hide"
            type="link"
            onClick={() => changeVisibility(song, 'hide')}
          >
            隐藏
          </Button>
        ) : null,
        access.canAdmin && song.status === 'HIDDEN' ? (
          <Button
            icon={<UndoOutlined />}
            key="restore"
            type="link"
            onClick={() => changeVisibility(song, 'restore')}
          >
            恢复
          </Button>
        ) : null,
        access.canAdmin && song.status !== 'DELETED' ? (
          <Button
            danger
            icon={<DeleteOutlined />}
            key="delete"
            type="link"
            onClick={() => deleteSong(song)}
          >
            删除
          </Button>
        ) : null,
        access.canAdmin
          && song.status === 'DELETED'
          && song.deletion?.state === 'PENDING'
          && Date.parse(song.deletion.purgeAfter) > now ? (
            <Button
              icon={<UndoOutlined />}
              key="undo-delete"
              type="link"
              onClick={() => undoDeleteSong(song)}
            >
              撤销删除
            </Button>
          ) : null,
      ],
    },
  ];

  return (
    <PageContainer title="歌曲与媒体版本">
      <ProTable<SongOptionView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: access.canAdmin ? 1060 : 760 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
        request={async (params) => {
          const response = await listSongs({
            query: params.title,
            status: params.status as SongStatus | undefined,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return { data: response.items, total: response.total, success: true };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
      />
      <RevisionDrawer
        song={selectedSong}
        canAdmin={access.canAdmin}
        open={Boolean(selectedSong)}
        onClose={() => setSelectedSong(undefined)}
        onChanged={reload}
      />
    </PageContainer>
  );
}
