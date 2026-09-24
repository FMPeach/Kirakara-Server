import {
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
import { beginSongEdit } from '@/features/submissions/api';
import {
  activateSongRevision,
  hideSong,
  listSongRevisions,
  listSongs,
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
      title={song ? `${song.title} · 媒体 revision` : '媒体 revision'}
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
              { title: '说明', dataIndex: 'note' },
              { title: '创建者', dataIndex: 'creator' },
              { title: '来源', dataIndex: 'source' },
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
                        render: (locations: SongRevisionView['assets'][number]['locations']) => (
                          <Space orientation="vertical" size={2}>
                            {locations.map((location) => (
                              <Typography.Text
                                key={location.id}
                                copyable={{ text: location.uri }}
                                delete={!location.enabled}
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
  const reload = () => void actionRef.current?.reload();

  const editSong = async (songId: string) => {
    setOpeningSongId(songId);
    try {
      const detail = await beginSongEdit(songId);
      history.push(`/submissions/${detail.submission.id}`);
    } catch {
      message.error('无法打开歌曲编辑，请重试');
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
      title: hiding ? `隐藏“${song.title}”？` : `恢复“${song.title}”？`,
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

  const columns: ProColumns<SongOptionView>[] = [
    {
      title: '标题或外显歌手',
      dataIndex: 'title',
      render: (_, song) => (
        <Space orientation="vertical" size={0}>
          <Typography.Text strong>{song.title}</Typography.Text>
          <Typography.Text type="secondary">{song.artistLine || '—'}</Typography.Text>
        </Space>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 120,
      valueEnum: {
        PUBLISHED: { text: '已发布', status: 'Success' },
        HIDDEN: { text: '已隐藏', status: 'Warning' },
        DRAFT: { text: '草稿', status: 'Default' },
        DELETED: { text: '已删除', status: 'Error' },
      },
      render: (_, song) => <Tag>{statusLabels[song.status]}</Tag>,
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
      width: access.canAdmin ? 330 : 110,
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
      ],
    },
  ];

  return (
    <PageContainer title="歌曲与媒体版本">
      <ProTable<SongOptionView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        search={{ labelWidth: 'auto' }}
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
