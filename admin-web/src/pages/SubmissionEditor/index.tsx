import {
  ArrowLeftOutlined,
  EditOutlined,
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
  ProFormSelect,
  ProFormText,
  ProFormTextArea,
} from '@ant-design/pro-components';
import { history, useParams } from '@umijs/max';
import {
  Alert,
  App,
  Button,
  Collapse,
  Form,
  Result,
  Space,
  Spin,
  Tag,
  Typography,
} from 'antd';
import { useCallback, useEffect, useRef, useState } from 'react';
import { listCategories } from '@/features/categories/api';
import {
  resolveTagEntry,
  listTags,
  suggestTags,
} from '@/features/tags/api';
import {
  beginSongEdit,
  getSubmission,
  matchSubmissionArtists,
  reopenSubmission,
  saveSubmission,
  submitSubmission,
  type ArtistKeywordMatchView,
  type SubmissionDetailView,
  type SubmissionTagInput,
} from '@/features/submissions/api';
import { submissionTypeLabels } from '@/features/submissions/labels';
import {
  buildSubmissionDraft,
  MAX_SUBMISSION_TAGS,
  type SubmissionFormValues,
  TAG_VALUE_PREFIX,
  tagValue,
} from '@/features/submissions/form-model';
import ArtistRelationTags from '@/components/ArtistRelationTags';
import SubmissionResourcePanel from '@/components/SubmissionResourcePanel';

const statusLabels = {
  DRAFT: '草稿',
  SUBMITTED: '已提交',
  REVIEWING: '审核中',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  PUBLISHED: '已发布',
};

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
          {validation.pendingArtistNames.length > 0 && (
            <Space size={[4, 4]} wrap>
              <Typography.Text>待审核歌手：</Typography.Text>
              {validation.pendingArtistNames.map((name) => (
                <Tag color="gold" key={name}>{name}</Tag>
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
    </ProCard>
  );
}

export default function SubmissionEditorPage() {
  const { id } = useParams<{ id: string }>();
  const { message, modal } = App.useApp();
  const formRef = useRef<ProFormInstance<SubmissionFormValues> | undefined>(undefined);
  const tagChoices = useRef(new Map<string, TagChoice>());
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
    label: artist.status === 'PENDING' ? `${artist.name}（待审核）` : artist.name,
    name: artist.name,
    status: artist.status,
    value: artist.id,
  }));

  return (
    <PageContainer
      title={detail.submission.title || '未命名投稿草稿'}
      subTitle={`${submissionTypeLabels[detail.submission.type]} · ${statusLabels[detail.submission.status]}`}
      extra={[
        <Button
          icon={<ArrowLeftOutlined />}
          key="back"
          onClick={() => history.push('/submissions')}
        >
          返回投稿列表
        </Button>,
        detail.submission.status === 'REJECTED' ? (
          <Button
            icon={<EditOutlined />}
            key="reopen"
            loading={working}
            type="primary"
            onClick={() => void run(async () => {
              applyDetail(await reopenSubmission(id));
              message.success('已恢复为草稿，可以按审核反馈修改');
            })}
          >
            按反馈修改
          </Button>
        ) : null,
        detail.submission.status === 'PUBLISHED' && detail.submission.resultSongId ? (
          <Button
            icon={<EditOutlined />}
            key="edit-song"
            loading={working}
            onClick={() => void run(async () => {
              const next = await beginSongEdit(detail.submission.resultSongId!);
              history.push(`/submissions/${next.submission.id}`);
            })}
          >
            编辑歌曲
          </Button>
        ) : null,
      ]}
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        {editable && <ValidationPanel detail={detail} />}
        {detail.submission.status === 'REJECTED' && (
          <Alert
            type="warning"
            showIcon
            title="审核未通过，可在这份投稿上继续修改"
            description={detail.submission.reviewerMessage || '审核员未填写反馈，请联系管理员确认原因。'}
          />
        )}
        {(detail.submission.status === 'SUBMITTED'
          || detail.submission.status === 'REVIEWING') && (
          <Alert
            type="info"
            showIcon
            title="正在等待审核，内容暂时锁定"
          />
        )}
        <MatchPanel matches={matches} />
        <ProForm<SubmissionFormValues>
          formRef={formRef}
          initialValues={valuesFromDetail(detail)}
          labelCol={{ xs: { span: 24 }, sm: { span: 5 }, lg: { span: 4 } }}
          layout="horizontal"
          readonly={!editable}
          wrapperCol={{ xs: { span: 24 }, sm: { span: 19 }, lg: { span: 16 } }}
          submitter={{
            render: () => editable
              ? [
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
                    立即投稿
                  </Button>,
                  <Button
                    icon={<SaveOutlined />}
                    key="save"
                    loading={working}
                    onClick={() => void run(async () => {
                      await persist();
                      message.success('草稿已保存');
                    })}
                  >
                    存为草稿
                  </Button>,
                ]
              : [],
          }}
        >
          <SubmissionResourcePanel
            submissionId={id}
            detail={detail}
            editable={editable}
            onChanged={async () => {
              applyDetail(await getSubmission(id));
            }}
          />

          <ProCard
            title="歌曲信息"
            variant="outlined"
            style={{ marginTop: 16 }}
          >
            <ProFormText
              label="标题"
              name="title"
              rules={[{ required: true, max: 200 }]}
            />
            <ProFormText
              label="歌手"
              name="artistLine"
              rules={[{ required: true, max: 500 }]}
            />
            <ProFormText name="primaryArtistId" hidden />
            <ProFormDependency name={['primaryArtistId']}>
              {({ primaryArtistId }) => (
                <Form.Item
                  label="歌手关联"
                  name="artists"
                  extra={editable ? (
                    <Button
                      icon={<SyncOutlined />}
                      loading={working}
                      size="small"
                      type="link"
                      onClick={() => void run(async () => {
                        await persist();
                        const result = await matchSubmissionArtists(id);
                        applyDetail(result.submission);
                        setMatches(result.keywordMatches);
                        message.success('已根据“歌手”文本刷新建议，关联仍可手动修正');
                      })}
                    >
                      根据“歌手”自动匹配
                    </Button>
                  ) : undefined}
                >
                  <ArtistRelationTags
                    initialOptions={initialArtistOptions}
                    primaryArtistId={primaryArtistId}
                    readonly={!editable}
                    onPrimaryArtistChange={(artistId) =>
                      formRef.current?.setFieldValue('primaryArtistId', artistId)}
                  />
                </Form.Item>
              )}
            </ProFormDependency>
            {editable ? (
              <ProFormSelect
              label={`标签（最多 ${MAX_SUBMISSION_TAGS} 个）`}
              name="tagValues"
              mode="tags"
              fieldProps={{
                maxCount: MAX_SUBMISSION_TAGS,
                labelRender: ({ value, label }) => {
                  const tag = detail.tags.find((item) => tagValue(item.id) === String(value));
                  return tag
                    ? tag.status === 'PENDING' ? `${tag.name}（待审核）` : tag.name
                    : label;
                },
              }}
              debounceTime={300}
              options={detail.tags.map((tag) => ({
                label: tag.status === 'PENDING' ? `${tag.name}（待审核）` : tag.name,
                value: tagValue(tag.id),
              }))}
              request={async ({ keyWords }) => {
                const selected = detail.tags.map((tag) => ({
                  label: tag.status === 'PENDING' ? `${tag.name}（待审核）` : tag.name,
                  value: tagValue(tag.id),
                }));
                const tags = keyWords?.trim()
                  ? await suggestTags(keyWords, 20)
                  : (await listTags({ status: 'ACTIVE', page: 1, pageSize: 50 })).items;
                const available = tags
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
                return [...selected, ...available.filter((tag) =>
                  !selected.some((item) => item.value === tag.value))];
              }}
              rules={[{
                type: 'array',
                max: MAX_SUBMISSION_TAGS,
                message: `最多选择 ${MAX_SUBMISSION_TAGS} 个标签`,
              }]}
              />
            ) : (
              <Form.Item label={`标签（最多 ${MAX_SUBMISSION_TAGS} 个）`}>
                <Space size={[6, 6]} wrap>
                  {detail.tags.length > 0
                    ? detail.tags.map((tag) => (
                        <Tag color={tag.status === 'PENDING' ? 'gold' : undefined} key={tag.id}>
                          {tag.name}{tag.status === 'PENDING' ? '（待审核）' : ''}
                        </Tag>
                      ))
                    : <Typography.Text type="secondary">尚未添加标签</Typography.Text>}
                </Space>
              </Form.Item>
            )}
            <Collapse
              ghost
              items={[{
                key: 'more',
                label: '更多信息',
                forceRender: true,
                children: (
                  <>
                    <ProFormSelect
                      label="歌曲分类"
                      name="categoryIds"
                      mode="multiple"
                      fieldProps={{
                        labelRender: ({ value, label }) =>
                          detail.categories.find((category) => category.id === String(value))?.name
                          ?? label,
                      }}
                      options={detail.categories.map((category) => ({
                        label: category.name,
                        value: category.id,
                      }))}
                      request={async () => {
                        const response = await listCategories({
                          type: 'song',
                          page: 1,
                          pageSize: 100,
                        });
                        const available = response.items
                          .filter((category) => category.status === 'ACTIVE')
                          .map((category) => ({ label: category.name, value: category.id }));
                        const selected = detail.categories.map((category) => ({
                          label: category.name,
                          value: category.id,
                        }));
                        return [...selected, ...available.filter((category) =>
                          !selected.some((item) => item.value === category.value))];
                      }}
                    />
                    <ProFormSelect
                      label="搜索提示"
                      name="searchHints"
                      mode="tags"
                      options={[]}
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
                      label="备注"
                      name="submitterMessage"
                      rules={[{ max: 2000 }]}
                    />
                  </>
                ),
              }]}
            />
          </ProCard>
        </ProForm>
      </Space>
    </PageContainer>
  );
}
