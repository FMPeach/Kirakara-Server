import {
  ArrowLeftOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  PlayCircleOutlined,
  SaveOutlined,
} from '@ant-design/icons';
import {
  EditableProTable,
  PageContainer,
  ProCard,
  type ProColumns,
  ProDescriptions,
  ProForm,
  type ProFormInstance,
  ProFormSelect,
  ProFormText,
  ProFormTextArea,
  ProTable,
} from '@ant-design/pro-components';
import { history, useModel, useParams } from '@umijs/max';
import { Alert, App, Button, Form, Result, Space, Spin, Tag, Typography } from 'antd';
import type { Key } from 'react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  BoundedHeading,
  BoundedTag,
  BoundedText,
} from '@/components/BoundedText';
import { listArtists, suggestArtists } from '@/features/artists/api';
import { listCategories } from '@/features/categories/api';
import {
  approveSubmission,
  getSubmissionReview,
  rejectSubmission,
  saveSubmissionReview,
  startSubmissionReview,
  type ReviewActionView,
  type SubmissionReviewDetailView,
} from '@/features/reviews/api';
import {
  buildReviewUpdate,
  MAX_REVIEW_TAGS,
  reviewValuesFromDetail,
  type ReviewArtistRow,
  type ReviewFormValues,
} from '@/features/reviews/form-model';
import { resolveTagEntry } from '@/features/tags/api';
import KirakaraReviewPlayer from '@/components/KirakaraReviewPlayer';
import SubmissionResourcePanel from '@/components/SubmissionResourcePanel';
import SubmissionTagInputField, {
  type SubmissionTagChoice,
} from '@/components/SubmissionTagInput';
import type { SubmissionTagInput } from '@/features/submissions/api';
import {
  TAG_VALUE_PREFIX,
  tagValue,
} from '@/features/submissions/form-model';
import { submissionTypeLabels } from '@/features/submissions/labels';

const statusLabels = {
  SUBMITTED: '待领取',
  REVIEWING: '审核中',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  PUBLISHED: '已发布',
  DRAFT: '草稿',
};

const commonRoles = [
  'vocal',
  'character_vocal',
  'voice_actor',
  'vocal_synth',
  'creator',
  'arranger',
  'composer',
  'lyricist',
  'circle',
];

function formatValues(values: string[]): string {
  return values.length > 0 ? values.join('、') : '—';
}

function resolutionForTagStatus(
  status: SubmissionTagChoice['status'],
): SubmissionTagInput['resolution'] {
  switch (status) {
    case 'PENDING':
      return 'NEW_PENDING';
    case 'MERGED':
      return 'MERGED';
    case 'DISABLED':
      return 'REJECTED';
    default:
      return 'MATCHED';
  }
}

function DiffPanel({ detail }: { detail: SubmissionReviewDetailView }) {
  const proposal = detail.submission;
  const current = detail.currentSong;
  const rows = [
    {
      key: 'title',
      field: '标题',
      before: current?.title ?? '（新建歌曲）',
      after: proposal.submission.title || '—',
    },
    {
      key: 'artistLine',
      field: 'artistLine',
      before: current?.artistLine ?? '（新建歌曲）',
      after: proposal.submission.artistLine || '—',
    },
    {
      key: 'categories',
      field: '分类',
      before: formatValues(current?.categoryIds ?? []),
      after: formatValues(proposal.categories.map((category) => category.name)),
    },
    {
      key: 'tags',
      field: '标签',
      before: formatValues(current?.tags ?? []),
      after: formatValues(proposal.tags
        .filter((tag) => tag.resolution !== 'REJECTED')
        .map((tag) => tag.name)),
    },
    {
      key: 'media',
      field: '媒体状态',
      before: formatValues((current?.assets ?? []).map(
        (asset) => `${asset.type} v${asset.version} ${asset.state}`,
      )),
      after: proposal.submission.type === 'EDIT_METADATA'
        || (proposal.submission.type === 'UPDATE_SONG' && proposal.files.length === 0)
        ? '保持当前 revision'
        : formatValues(proposal.files.map(
            (file) => `${file.type} · ${file.provider} · ${file.state}`,
          )),
    },
  ].map((row) => ({ ...row, changed: row.before !== row.after }));

  return (
    <ProCard title="发布前后差异" variant="outlined">
      <ProTable
        columns={[
          { title: '字段', dataIndex: 'field', width: 130 },
          {
            title: '当前已发布值',
            dataIndex: 'before',
            width: 360,
            render: (_, row) => <BoundedText value={row.before} />,
          },
          {
            title: '本次拟发布值',
            dataIndex: 'after',
            width: 360,
            render: (_, row) => <BoundedText value={row.after} />,
          },
          {
            title: '结果',
            dataIndex: 'changed',
            width: 90,
            render: (_, row) => row.changed
              ? <Tag color="gold">有变化</Tag>
              : <Tag>不变</Tag>,
          },
        ]}
        dataSource={rows}
        rowKey="key"
        scroll={{ x: 940 }}
        search={false}
        options={false}
        pagination={false}
        tableLayout="fixed"
        toolBarRender={false}
      />
    </ProCard>
  );
}

function ReviewHistory({ actions }: { actions: ReviewActionView[] }) {
  return (
    <ProCard title="审核操作记录" variant="outlined">
      <ProTable<ReviewActionView>
        columns={[
          { title: '时间', dataIndex: 'createdAt', valueType: 'dateTime', width: 180 },
          {
            title: '审核员',
            dataIndex: 'reviewerName',
            width: 160,
            render: (_, action) => <BoundedText value={action.reviewerName} />,
          },
          {
            title: '操作',
            dataIndex: 'action',
            width: 140,
            valueEnum: {
              START_REVIEW: { text: '领取审核', status: 'Processing' },
              UPDATE: { text: '保存修正', status: 'Default' },
              APPROVE: { text: '批准发布', status: 'Success' },
              REJECT: { text: '驳回', status: 'Error' },
            },
          },
          {
            title: '说明',
            dataIndex: 'message',
            width: 360,
            render: (_, action) => <BoundedText value={action.message} />,
          },
        ]}
        dataSource={actions}
        rowKey="id"
        scroll={{ x: 840 }}
        search={false}
        options={false}
        pagination={false}
        tableLayout="fixed"
        toolBarRender={false}
      />
    </ProCard>
  );
}

export default function ReviewEditorPage() {
  const { id } = useParams<{ id: string }>();
  const { initialState } = useModel('@@initialState');
  const { message, modal } = App.useApp();
  const formRef = useRef<ProFormInstance<ReviewFormValues> | undefined>(undefined);
  const rowSequence = useRef(0);
  const artistNames = useRef(new Map<string, string>());
  const tagChoices = useRef(new Map<string, SubmissionTagChoice>());
  const [detail, setDetail] = useState<SubmissionReviewDetailView>();
  const [artists, setArtists] = useState<ReviewArtistRow[]>([]);
  const [artistEditableKeys, setArtistEditableKeys] = useState<Key[]>([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [working, setWorking] = useState(false);

  const applyDetail = useCallback((next: SubmissionReviewDetailView) => {
    const values = reviewValuesFromDetail(next.submission);
    values.artists.forEach((artist) => {
      if (artist.artistId && artist.artistName) {
        artistNames.current.set(artist.artistId, artist.artistName);
      }
    });
    next.submission.tags
      .filter((tag) => tag.resolution !== 'REJECTED')
      .forEach((tag) => {
        tagChoices.current.set(tagValue(tag.id), {
          tagId: tag.id,
          name: tag.name,
          status: tag.status,
          submittedText: tag.submittedText,
        });
      });
    setDetail(next);
    setArtists(values.artists);
    setArtistEditableKeys(values.artists.map((artist) => artist.key));
    formRef.current?.setFieldsValue(values.form);
  }, []);

  const refreshResources = useCallback(async () => {
    if (!id) {
      return;
    }
    setDetail(await getSubmissionReview(id));
  }, [id]);

  useEffect(() => {
    if (!id) {
      setFailed(true);
      setLoading(false);
      return;
    }
    let active = true;
    void getSubmissionReview(id)
      .then((next) => {
        if (!active) {
          return;
        }
        applyDetail(next);
      })
      .catch(() => {
        if (active) {
          setFailed(true);
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [applyDetail, id]);

  const summary = detail?.submission.submission;
  const assignedToMe = summary?.status === 'REVIEWING'
    && summary.reviewerId === initialState?.currentUser?.id;
  const editable = Boolean(assignedToMe);

  const primaryArtistOptions = useMemo(
    () => artists
      .filter((artist) => artist.artistId)
      .map((artist) => ({
        label: artist.artistName
          ?? artistNames.current.get(artist.artistId as string)
          ?? `#${artist.artistId}`,
        value: artist.artistId as string,
      })),
    [artists],
  );

  const artistColumns: ProColumns<ReviewArtistRow>[] = [
    {
      title: '歌手',
      dataIndex: 'artistId',
      width: 320,
      valueType: 'select',
      request: async ({ keyWords }) => {
        const options = keyWords?.trim()
          ? await suggestArtists(keyWords, 20)
          : (await listArtists({ status: 'ACTIVE', page: 1, pageSize: 100 })).items;
        options.forEach((artist) => artistNames.current.set(artist.id, artist.name));
        return options.map((artist) => ({
          label: `${artist.name} · ${artist.type}`,
          value: artist.id,
        }));
      },
      fieldProps: { showSearch: true },
      formItemProps: { rules: [{ required: true, message: '请选择歌手' }] },
    },
    {
      title: '角色',
      dataIndex: 'role',
      width: 220,
      valueType: 'select',
      fieldProps: {
        showSearch: true,
        options: commonRoles.map((role) => ({ label: role, value: role })),
      },
      formItemProps: { rules: [{ required: true, message: '请选择或输入角色' }] },
    },
    { title: '公开显示', dataIndex: 'display', valueType: 'switch', width: 110 },
    {
      title: '来源',
      dataIndex: 'source',
      editable: false,
      width: 120,
      render: () => <Tag color="purple">审核员修正</Tag>,
    },
    {
      title: '操作',
      valueType: 'option',
      editable: false,
      width: 90,
      render: (_, row) => editable
        ? [
            <Button
              danger
              key="delete"
              type="link"
              onClick={() => setArtists((current) =>
                current.filter((artist) => artist.key !== row.key))}
            >
              删除
            </Button>,
          ]
        : [],
    },
  ];

  const run = async (action: () => Promise<void>) => {
    setWorking(true);
    try {
      await action();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '操作失败，请重试');
    } finally {
      setWorking(false);
    }
  };

  const resolveTagValue = async (value: string): Promise<SubmissionTagInput> => {
    if (value.startsWith(TAG_VALUE_PREFIX)) {
      const selected = tagChoices.current.get(value);
      if (!selected) {
        throw new Error('标签选项已失效，请删除后重新选择');
      }
      return {
        tagId: selected.tagId,
        submittedText: selected.submittedText,
        resolution: resolutionForTagStatus(selected.status),
      };
    }
    const resolved = await resolveTagEntry(value);
    const choice: SubmissionTagChoice = {
      tagId: resolved.tag.id,
      name: resolved.tag.name,
      status: resolved.tag.status,
      submittedText: value.trim(),
    };
    tagChoices.current.set(tagValue(choice.tagId), choice);
    return {
      tagId: choice.tagId,
      submittedText: choice.submittedText,
      resolution: resolutionForTagStatus(choice.status),
    };
  };

  const persist = async (): Promise<SubmissionReviewDetailView> => {
    if (!id) {
      throw new Error('缺少投稿 ID');
    }
    const values = await formRef.current?.validateFields();
    if (!values) {
      throw new Error('审核表单尚未就绪');
    }
    const saved = await saveSubmissionReview(
      id,
      await buildReviewUpdate(values, artists, resolveTagValue),
    );
    applyDetail(saved);
    return saved;
  };

  if (loading) {
    return (
      <PageContainer title="投稿审核">
        <Spin size="large" />
      </PageContainer>
    );
  }
  if (failed || !detail || !summary || !id) {
    return (
      <PageContainer title="投稿审核">
        <Result
          status="404"
          title="无法读取审核详情"
          subTitle="投稿不存在、尚未提交，或当前账号没有审核权限。"
          extra={<Button onClick={() => history.push('/reviews/songs')}>返回审核队列</Button>}
        />
      </PageContainer>
    );
  }

  const proposedDescription = {
    title: summary.title || '—',
    artistLine: summary.artistLine || '—',
    primaryArtist: summary.primaryArtistId ? `#${summary.primaryArtistId}` : '—',
    resources: formatValues(detail.submission.files.map(
      (file) => `${file.type}:${file.state}`,
    )),
  };
  const currentDescription = detail.currentSong
    ? {
        title: detail.currentSong.title,
        artistLine: detail.currentSong.artistLine || '—',
        primaryArtist: detail.currentSong.primaryArtistId
          ? `#${detail.currentSong.primaryArtistId}`
          : '—',
        resources: formatValues(detail.currentSong.assets.map(
          (asset) => `${asset.type}:v${asset.version}`,
        )),
      }
    : {
        title: '（新建歌曲）',
        artistLine: '—',
        primaryArtist: '—',
        resources: '—',
      };
  const descriptionColumns = [
    { title: '标题', dataIndex: 'title', ellipsis: true },
    { title: 'artistLine', dataIndex: 'artistLine', ellipsis: true },
    { title: '主歌手', dataIndex: 'primaryArtist', ellipsis: true },
    { title: '媒体', dataIndex: 'resources', ellipsis: true },
  ];

  return (
    <PageContainer
      title={<BoundedHeading value={summary.title} fallback="未命名投稿" />}
      subTitle={(
        <BoundedHeading
          value={`${submissionTypeLabels[summary.type]} · ${statusLabels[summary.status]}`}
        />
      )}
      extra={[
        <Button
          icon={<ArrowLeftOutlined />}
          key="back"
          onClick={() => history.push('/reviews/songs')}
        >
          返回审核队列
        </Button>,
        summary.status === 'SUBMITTED' ? (
          <Button
            icon={<PlayCircleOutlined />}
            key="claim"
            loading={working}
            type="primary"
            onClick={() => void run(async () => {
              applyDetail(await startSubmissionReview(id));
              message.success('已领取，该投稿现在由你负责审核');
            })}
          >
            领取并开始审核
          </Button>
        ) : null,
      ]}
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        {summary.status === 'REVIEWING' && !assignedToMe && (
          <Alert
            type="warning"
            showIcon
            title={(
              <BoundedHeading value={`该投稿由 ${summary.reviewerName ?? '其他审核员'} 负责`} />
            )}
          />
        )}
        {summary.status === 'PUBLISHED' && (
          <Alert
            type="success"
            showIcon
            title={`已原子发布到歌曲 #${summary.resultSongId}`}
            description={summary.publishedRevisionId
              ? `本次生成媒体 revision #${summary.publishedRevisionId}，旧 revision 仍保留可回切。`
              : '本次只修改元数据，沿用原媒体 revision。'}
          />
        )}

        <KirakaraReviewPlayer detail={detail} />

        <ProCard split="vertical" gutter={16}>
          <ProCard>
            <ProDescriptions
              title="当前已发布值"
              column={1}
              dataSource={currentDescription}
              columns={descriptionColumns}
            />
          </ProCard>
          <ProCard>
            <ProDescriptions
              title="投稿拟发布值"
              column={1}
              dataSource={proposedDescription}
              columns={descriptionColumns}
            />
          </ProCard>
        </ProCard>

        <DiffPanel detail={detail} />

        <ProForm<ReviewFormValues>
          formRef={formRef}
          initialValues={reviewValuesFromDetail(detail.submission).form}
          layout="vertical"
          readonly={!editable}
          submitter={false}
        >
          <ProCard title="审核修正" variant="outlined">
            <ProFormText
              label="歌曲标题"
              name="title"
              rules={[{ required: true, max: 200 }]}
            />
            <ProFormText
              label="外显歌手 artistLine"
              name="artistLine"
              rules={[{ required: true, max: 500 }]}
            />
            <ProFormText
              label="封面色"
              name="coverColor"
              rules={[{
                pattern: /^#?[0-9a-fA-F]{6}$/,
                message: '请输入 6 位十六进制颜色',
              }]}
            />
            <ProFormTextArea
              label="审核说明"
              name="reviewerMessage"
              rules={[{ max: 2000 }]}
            />
          </ProCard>

          <ProCard
            title="关联歌手"
            variant="outlined"
          >
            <EditableProTable<ReviewArtistRow>
              rowKey="key"
              columns={artistColumns}
              value={artists}
              onChange={(next) => setArtists([...next])}
              controlled
              recordCreatorProps={editable
                ? {
                    position: 'bottom',
                    creatorButtonText: '添加歌手关联',
                    record: () => ({
                      key: `artist:new:${++rowSequence.current}`,
                      role: 'vocal',
                      display: true,
                    }),
                  }
                : false}
              editable={{
                type: 'multiple',
                editableKeys: editable ? artistEditableKeys : [],
                onChange: setArtistEditableKeys,
                actionRender: () => [],
              }}
              pagination={false}
              scroll={{ x: 860 }}
              search={false}
              options={false}
              tableLayout="fixed"
            />
            <ProFormSelect
              label="主歌手"
              name="primaryArtistId"
              allowClear
              options={primaryArtistOptions}
            />
          </ProCard>

          <ProCard title="分类、标签与检索提示" variant="outlined">
            <ProFormSelect
              fieldProps={{ maxTagTextLength: 40 }}
              label="歌曲分类"
              name="categoryIds"
              mode="multiple"
              request={async () => {
                const page = await listCategories({
                  type: 'song',
                  page: 1,
                  pageSize: 100,
                });
                return page.items
                  .filter((category) => category.status === 'ACTIVE')
                  .map((category) => ({ label: category.name, value: category.id }));
              }}
            />
            {editable ? (
              <Form.Item
                label={`标签（最多 ${MAX_REVIEW_TAGS} 个）`}
                name="tagValues"
                rules={[{
                  type: 'array',
                  max: MAX_REVIEW_TAGS,
                  message: `最多选择 ${MAX_REVIEW_TAGS} 个标签`,
                }]}
              >
                <SubmissionTagInputField
                  initialChoices={detail.submission.tags
                    .filter((tag) => tag.resolution !== 'REJECTED')
                    .map((tag) => ({
                      tagId: tag.id,
                      name: tag.name,
                      status: tag.status,
                      submittedText: tag.submittedText,
                    }))}
                  maxCount={MAX_REVIEW_TAGS}
                  onChoice={(choice) => {
                    tagChoices.current.set(tagValue(choice.tagId), choice);
                  }}
                />
              </Form.Item>
            ) : (
              <Form.Item label={`标签（最多 ${MAX_REVIEW_TAGS} 个）`}>
                <Space size={[6, 6]} wrap>
                  {detail.submission.tags.some((tag) => tag.resolution !== 'REJECTED')
                    ? detail.submission.tags
                        .filter((tag) => tag.resolution !== 'REJECTED')
                        .map((tag) => (
                          <BoundedTag
                            color={tag.status === 'PENDING' ? 'gold' : undefined}
                            key={tag.id}
                            text={`${tag.name}${tag.status === 'PENDING' ? '（待审核）' : ''}`}
                          />
                        ))
                    : <Typography.Text type="secondary">尚未添加标签</Typography.Text>}
                </Space>
              </Form.Item>
            )}
            <ProFormSelect
              fieldProps={{ maxTagTextLength: 40 }}
              label="搜索提示"
              name="searchHints"
              mode="tags"
              options={[]}
            />
          </ProCard>
        </ProForm>

        {summary.type === 'EDIT_METADATA' ? (
          <Alert
            type="info"
            showIcon
            title="纯元数据投稿不接受资源上传"
          />
        ) : (
          <SubmissionResourcePanel
            submissionId={id}
            detail={detail.submission}
            editable={editable}
            onChanged={refreshResources}
          />
        )}

        {editable && (
          <ProCard variant="outlined">
            <Space wrap>
              <Button
                icon={<SaveOutlined />}
                loading={working}
                onClick={() => void run(async () => {
                  await persist();
                  message.success('审核修正已保存');
                })}
              >
                保存审核修正
              </Button>
              <Button
                icon={<CheckCircleOutlined />}
                loading={working}
                type="primary"
                onClick={() => void run(async () => {
                  const saved = await persist();
                  if (!saved.submission.validation.validForSubmit) {
                    message.warning('仍有服务端校验错误，不能批准发布');
                    return;
                  }
                  const confirmed = await new Promise<boolean>((resolve) => {
                    modal.confirm({
                      title: '确认批准并发布？',
                      content: '歌曲、关联、标签、媒体 revision、投稿状态和审计记录将在同一事务中写入。',
                      okText: '批准并发布',
                      cancelText: '继续检查',
                      onOk: () => resolve(true),
                      onCancel: () => resolve(false),
                    });
                  });
                  if (!confirmed) {
                    return;
                  }
                  applyDetail(await approveSubmission(
                    id,
                    saved.submission.submission.reviewerMessage,
                  ));
                  message.success('投稿已原子批准并发布');
                })}
              >
                批准并发布
              </Button>
              <ProForm<{ message: string }>
                submitter={false}
                layout="inline"
                onFinish={async (values) => {
                  await run(async () => {
                    applyDetail(await rejectSubmission(id, values.message));
                    message.success('投稿已驳回');
                  });
                  return true;
                }}
              >
                <ProFormTextArea
                  name="message"
                  placeholder="填写驳回原因"
                  rules={[{ required: true, max: 2000 }]}
                  fieldProps={{ autoSize: { minRows: 1, maxRows: 4 } }}
                />
                <Button
                  danger
                  htmlType="submit"
                  icon={<CloseCircleOutlined />}
                  loading={working}
                >
                  驳回
                </Button>
              </ProForm>
            </Space>
          </ProCard>
        )}

        <ReviewHistory actions={detail.actions} />
      </Space>
    </PageContainer>
  );
}
