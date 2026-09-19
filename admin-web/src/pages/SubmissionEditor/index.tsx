import {
  ArrowLeftOutlined,
  SaveOutlined,
  SendOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import {
  PageContainer,
  ProCard,
  ProForm,
  ProFormDependency,
  type ProFormInstance,
  ProFormList,
  ProFormSelect,
  ProFormSwitch,
  ProFormText,
  ProFormTextArea,
} from '@ant-design/pro-components';
import { history, useParams } from '@umijs/max';
import { Alert, App, Button, Result, Space, Spin, Tag, Typography } from 'antd';
import { useCallback, useEffect, useRef, useState } from 'react';
import { listArtists, suggestArtists } from '@/features/artists/api';
import { listCategories } from '@/features/categories/api';
import {
  resolveTagEntry,
  listTags,
  suggestTags,
} from '@/features/tags/api';
import {
  getSubmission,
  matchSubmissionArtists,
  saveSubmission,
  submitSubmission,
  type ArtistKeywordMatchView,
  type SubmissionDetailView,
  type SubmissionTagInput,
} from '@/features/submissions/api';
import {
  buildSubmissionDraft,
  MAX_SUBMISSION_TAGS,
  type SubmissionFormValues,
  TAG_VALUE_PREFIX,
  tagValue,
} from '@/features/submissions/form-model';

const typeLabels = {
  NEW_SONG: '新歌投稿',
  EDIT_METADATA: '修改元数据',
  REPLACE_MEDIA: '替换资源',
};

const statusLabels = {
  DRAFT: '草稿',
  SUBMITTED: '已提交',
  REVIEWING: '审核中',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  PUBLISHED: '已发布',
};

const matchSourceLabels = {
  AUTO: '自动建议',
  USER: '投稿者修正',
  REVIEWER: '审核员修正',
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

interface TagChoice {
  tagId: string;
  name: string;
  status: 'ACTIVE' | 'PENDING';
  submittedText: string;
}

function valuesFromDetail(detail: SubmissionDetailView): SubmissionFormValues {
  return {
    title: detail.submission.title,
    artistLine: detail.submission.artistLine,
    primaryArtistId: detail.submission.primaryArtistId,
    coverColor: detail.submission.coverColor,
    submitterMessage: detail.submission.submitterMessage,
    artists: detail.artists.map((artist) => ({
      artistId: artist.id,
      role: artist.role,
      display: artist.display,
      matchSource: artist.matchSource,
      matchScore: artist.matchScore,
    })),
    categoryIds: detail.categories.map((category) => category.id),
    tagValues: detail.tags.map((tag) => tagValue(tag.id)),
    searchHints: detail.searchHints,
  };
}

function ValidationPanel({ detail }: { detail: SubmissionDetailView }) {
  const validation = detail.validation;
  if (validation.validForSubmit) {
    return (
      <Alert
        title="服务端校验通过"
        description="当前草稿可以提交审核。提交后将锁定投稿者侧编辑。"
        showIcon
        type="success"
      />
    );
  }
  return (
    <Alert
      title="提交前仍需处理"
      description={
        <Space orientation="vertical" size={6}>
          {validation.issues.map((issue) => (
            <Typography.Text
              key={`${issue.code}:${issue.field}`}
              type={issue.level === 'ERROR' ? 'danger' : 'warning'}
            >
              {issue.message}
            </Typography.Text>
          ))}
          {validation.unmatchedArtistKeywords.length > 0 && (
            <Space size={[4, 4]} wrap>
              <Typography.Text>未确认歌手：</Typography.Text>
              {validation.unmatchedArtistKeywords.map((keyword) => (
                <Tag color="warning" key={keyword}>{keyword}</Tag>
              ))}
            </Space>
          )}
          {validation.pendingTagNames.length > 0 && (
            <Space size={[4, 4]} wrap>
              <Typography.Text>待审核标签：</Typography.Text>
              {validation.pendingTagNames.map((name) => (
                <Tag color="gold" key={name}>{name}</Tag>
              ))}
            </Space>
          )}
          {validation.missingResourceTypes.length > 0 && (
            <Typography.Text type="danger">
              缺少资源：{validation.missingResourceTypes.join('、')}
            </Typography.Text>
          )}
        </Space>
      }
      showIcon
      type="warning"
    />
  );
}

function MatchPanel({ matches }: { matches: ArtistKeywordMatchView[] }) {
  if (matches.length === 0) {
    return null;
  }
  return (
    <ProCard title="本次自动匹配结果" variant="outlined">
      <Space size={[8, 8]} wrap>
        {matches.map((match) => {
          const recommended = match.suggestions.find(
            (candidate) => candidate.id === match.recommendedArtistId,
          );
          return (
            <Tag color={recommended ? 'blue' : 'warning'} key={match.keyword}>
              {match.keyword} → {recommended?.name ?? '无可靠精确匹配'}
            </Tag>
          );
        })}
      </Space>
      <Typography.Paragraph type="secondary" style={{ marginTop: 12 }}>
        这些只是建议。你可以删除、换选歌手、调整角色和显示顺序；任何修改都会由服务端标记为 USER，且不会反写 artistLine。
      </Typography.Paragraph>
    </ProCard>
  );
}

export default function SubmissionEditorPage() {
  const { id } = useParams<{ id: string }>();
  const { message, modal } = App.useApp();
  const formRef = useRef<ProFormInstance<SubmissionFormValues> | undefined>(undefined);
  const tagChoices = useRef(new Map<string, TagChoice>());
  const artistNames = useRef(new Map<string, string>());
  const [detail, setDetail] = useState<SubmissionDetailView>();
  const [matches, setMatches] = useState<ArtistKeywordMatchView[]>([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [working, setWorking] = useState(false);

  const applyDetail = useCallback((next: SubmissionDetailView) => {
    next.tags.forEach((tag) => {
      if (tag.status === 'ACTIVE' || tag.status === 'PENDING') {
        tagChoices.current.set(tagValue(tag.id), {
          tagId: tag.id,
          name: tag.name,
          status: tag.status,
          submittedText: tag.submittedText,
        });
      }
    });
    next.artists.forEach((artist) => artistNames.current.set(artist.id, artist.name));
    setDetail(next);
    formRef.current?.setFieldsValue(valuesFromDetail(next));
  }, []);

  useEffect(() => {
    if (!id) {
      setFailed(true);
      setLoading(false);
      return;
    }
    let active = true;
    void getSubmission(id)
      .then((next) => {
        if (active) {
          applyDetail(next);
        }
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

  const resolveTagValue = async (value: string): Promise<SubmissionTagInput> => {
    if (value.startsWith(TAG_VALUE_PREFIX)) {
      const selected = tagChoices.current.get(value);
      if (!selected) {
        throw new Error('标签选项已失效，请删除后重新选择');
      }
      return {
        tagId: selected.tagId,
        submittedText: selected.submittedText,
        resolution: selected.status === 'PENDING' ? 'NEW_PENDING' : 'MATCHED',
      };
    }
    const resolved = await resolveTagEntry(value);
    const choice: TagChoice = {
      tagId: resolved.tag.id,
      name: resolved.tag.name,
      status: resolved.tag.status,
      submittedText: value.trim(),
    };
    tagChoices.current.set(tagValue(choice.tagId), choice);
    return {
      tagId: choice.tagId,
      submittedText: choice.submittedText,
      resolution: choice.status === 'PENDING' ? 'NEW_PENDING' : 'MATCHED',
    };
  };

  const persist = async (): Promise<SubmissionDetailView> => {
    if (!id) {
      throw new Error('缺少投稿 ID');
    }
    const values = await formRef.current?.validateFields();
    if (!values) {
      throw new Error('表单尚未就绪');
    }
    const draft = await buildSubmissionDraft(values, resolveTagValue);
    const saved = await saveSubmission(id, draft);
    applyDetail(saved);
    return saved;
  };

  const run = async (action: () => Promise<void>) => {
    setWorking(true);
    try {
      await action();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '操作失败，请检查输入');
    } finally {
      setWorking(false);
    }
  };

  if (loading) {
    return (
      <PageContainer title="投稿编辑">
        <Spin size="large" />
      </PageContainer>
    );
  }
  if (failed || !detail || !id) {
    return (
      <PageContainer title="投稿编辑">
        <Result
          status="404"
          title="无法读取投稿"
          subTitle="投稿不存在，或不属于当前账号。"
          extra={<Button onClick={() => history.push('/submissions')}>返回列表</Button>}
        />
      </PageContainer>
    );
  }

  const editable = detail.submission.status === 'DRAFT';
  const initialArtistOptions = detail.artists.map((artist) => ({
    label: artist.name,
    value: artist.id,
  }));

  return (
    <PageContainer
      title={detail.submission.title || '未命名投稿草稿'}
      subTitle={`${typeLabels[detail.submission.type]} · ${statusLabels[detail.submission.status]}`}
      extra={[
        <Button
          icon={<ArrowLeftOutlined />}
          key="back"
          onClick={() => history.push('/submissions')}
        >
          返回投稿列表
        </Button>,
      ]}
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <ValidationPanel detail={detail} />
        <MatchPanel matches={matches} />
        <ProForm<SubmissionFormValues>
          formRef={formRef}
          initialValues={valuesFromDetail(detail)}
          layout="vertical"
          readonly={!editable}
          submitter={{
            render: () => editable
              ? [
                  <Button
                    icon={<SaveOutlined />}
                    key="save"
                    loading={working}
                    onClick={() => void run(async () => {
                      await persist();
                      message.success('草稿已保存');
                    })}
                  >
                    保存草稿
                  </Button>,
                  <Button
                    icon={<SyncOutlined />}
                    key="match"
                    loading={working}
                    onClick={() => void run(async () => {
                      await persist();
                      const result = await matchSubmissionArtists(id);
                      applyDetail(result.submission);
                      setMatches(result.keywordMatches);
                      message.success('自动建议已刷新，所有关联仍可手动修正');
                    })}
                  >
                    保存并匹配歌手
                  </Button>,
                  <Button
                    icon={<SendOutlined />}
                    key="submit"
                    loading={working}
                    type="primary"
                    onClick={() => void run(async () => {
                      const saved = await persist();
                      if (!saved.validation.validForSubmit) {
                        message.warning('请先处理上方列出的必填项或缺失资源');
                        return;
                      }
                      const confirmed = await new Promise<boolean>((resolve) => {
                        modal.confirm({
                          title: '确认提交审核？',
                          content: '提交后投稿者侧将不能继续修改此版本。',
                          okText: '提交审核',
                          cancelText: '继续编辑',
                          onOk: () => resolve(true),
                          onCancel: () => resolve(false),
                        });
                      });
                      if (!confirmed) {
                        return;
                      }
                      applyDetail(await submitSubmission(id));
                      message.success('投稿已提交审核');
                    })}
                  >
                    提交审核
                  </Button>,
                ]
              : [],
          }}
        >
          <ProCard title="基础元数据" variant="outlined">
            <ProFormText
              label="歌曲标题"
              name="title"
              rules={[{ required: true, max: 200 }]}
            />
            <ProFormText
              label="外显歌手 artistLine"
              name="artistLine"
              rules={[{ required: true, max: 500 }]}
              extra="这是直接保存的纯文本。自动匹配只生成关联建议，永远不会覆盖这里。"
            />
            <ProFormText
              label="封面色"
              name="coverColor"
              placeholder="例如 45A3FF"
              rules={[{
                pattern: /^#?[0-9a-fA-F]{6}$/,
                message: '请输入 6 位十六进制颜色',
              }]}
            />
            <ProFormTextArea
              label="给审核员的说明"
              name="submitterMessage"
              rules={[{ max: 2000 }]}
            />
          </ProCard>

          <ProCard
            title="关联歌手"
            subTitle="顺序、角色、是否显示、主歌手都可人工修正"
            variant="outlined"
          >
            <ProFormList
              name="artists"
              creatorButtonProps={{ creatorButtonText: '手动添加歌手关联' }}
              copyIconProps={false}
              creatorRecord={{ role: 'vocal', display: true, matchSource: 'USER' }}
            >
              <ProFormSelect
                label="歌手"
                name="artistId"
                showSearch
                debounceTime={300}
                options={initialArtistOptions}
                request={async ({ keyWords }) => {
                  const artists = keyWords?.trim()
                    ? await suggestArtists(keyWords, 20)
                    : (await listArtists({ status: 'ACTIVE', page: 1, pageSize: 100 })).items;
                  artists.forEach((artist) => artistNames.current.set(artist.id, artist.name));
                  return artists.map((artist) => ({
                    label: `${artist.name} · ${artist.type}`,
                    value: artist.id,
                  }));
                }}
                rules={[{ required: true, message: '请选择歌手' }]}
              />
              <ProFormSelect
                label="角色"
                name="role"
                showSearch
                options={commonRoles.map((role) => ({ label: role, value: role }))}
                rules={[{ required: true }]}
              />
              <ProFormSwitch label="公开显示" name="display" />
              <ProFormSelect
                label="来源"
                name="matchSource"
                readonly
                options={Object.entries(matchSourceLabels).map(([value, label]) => ({
                  label,
                  value,
                }))}
              />
            </ProFormList>
            <ProFormDependency name={['artists']}>
              {({ artists }) => (
                <ProFormSelect
                  label="主歌手"
                  name="primaryArtistId"
                  allowClear
                  options={(artists ?? [])
                    .filter((artist: { artistId?: string }) => artist.artistId)
                    .map((artist: { artistId: string }) => ({
                      label: artistNames.current.get(artist.artistId) ?? `#${artist.artistId}`,
                      value: artist.artistId,
                    }))}
                  extra="主歌手必须是上方已关联歌手之一。"
                />
              )}
            </ProFormDependency>
          </ProCard>

          <ProCard title="分类、标签与检索提示" variant="outlined">
            <ProFormSelect
              label="歌曲分类"
              name="categoryIds"
              mode="multiple"
              request={async () => {
                const response = await listCategories({
                  type: 'song',
                  page: 1,
                  pageSize: 100,
                });
                return response.items
                  .filter((category) => category.status === 'ACTIVE')
                  .map((category) => ({ label: category.name, value: category.id }));
              }}
            />
            <ProFormSelect
              label={`标签（最多 ${MAX_SUBMISSION_TAGS} 个）`}
              name="tagValues"
              mode="tags"
              debounceTime={300}
              options={detail.tags.map((tag) => ({
                label: tag.status === 'PENDING' ? `${tag.name}（待审核）` : tag.name,
                value: tagValue(tag.id),
              }))}
              request={async ({ keyWords }) => {
                const tags = keyWords?.trim()
                  ? await suggestTags(keyWords, 20)
                  : (await listTags({ status: 'ACTIVE', page: 1, pageSize: 50 })).items;
                return tags
                  .filter((tag) => tag.status === 'ACTIVE' || tag.status === 'PENDING')
                  .map((tag) => {
                    const value = tagValue(tag.id);
                    tagChoices.current.set(value, {
                      tagId: tag.id,
                      name: tag.name,
                      status: tag.status === 'PENDING' ? 'PENDING' : 'ACTIVE',
                      submittedText: tag.name,
                    });
                    return {
                      label: tag.status === 'PENDING'
                        ? `${tag.name}（待审核）`
                        : tag.name,
                      value,
                    };
                  });
              }}
              fieldProps={{ maxCount: MAX_SUBMISSION_TAGS }}
              rules={[{
                type: 'array',
                max: MAX_SUBMISSION_TAGS,
                message: `最多选择 ${MAX_SUBMISSION_TAGS} 个标签`,
              }]}
              extra="输入后按 Enter：精确匹配已有名称/别名，否则创建待审核标签。"
            />
            <ProFormSelect
              label="搜索提示"
              name="searchHints"
              mode="tags"
              options={[]}
              extra="输入一个提示后按 Enter；重复项会在保存时去除。"
            />
          </ProCard>

          <ProCard title="资源状态" variant="outlined">
            {detail.files.length > 0 ? (
              <Space size={[8, 8]} wrap>
                {detail.files.map((file) => (
                  <Tag color={file.state === 'READY' ? 'success' : 'processing'} key={file.id}>
                    {file.type} · {file.originalFilename} · {file.state}
                  </Tag>
                ))}
              </Space>
            ) : (
              <Alert
                title="尚无投稿资源"
                description="实际上传、校验和默认存储目标在 Phase 5 接入；前端不会写死 B2、Cloudflare 或生产域名。元数据修改投稿不要求上传新资源。"
                showIcon
                type={detail.submission.type === 'EDIT_METADATA' ? 'info' : 'warning'}
              />
            )}
          </ProCard>
        </ProForm>
      </Space>
    </PageContainer>
  );
}
