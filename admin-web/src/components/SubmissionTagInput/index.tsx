import { App, Select } from 'antd';
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  normalizeTagTerm,
  suggestTags,
  type TagStatus,
} from '@/features/tags/api';
import {
  TAG_VALUE_PREFIX,
  tagValue,
} from '@/features/submissions/form-model';
import {
  buildTagSearchChoices,
  cleanTagInput,
  tagChoiceForEnter,
  type TagSearchChoice,
} from './model';

export interface SubmissionTagChoice {
  tagId: string;
  name: string;
  status: TagStatus;
  submittedText: string;
}

interface TagSelectOption {
  choice: TagSearchChoice;
  label: string;
  value: string;
}

interface Props {
  initialChoices: SubmissionTagChoice[];
  maxCount: number;
  onChange?: (values: string[]) => void;
  onChoice?: (choice: SubmissionTagChoice) => void;
  value?: string[];
}

function choiceFromSearch(choice: TagSearchChoice): SubmissionTagChoice | undefined {
  if (choice.kind !== 'existing') {
    return undefined;
  }
  return {
    tagId: choice.suggestion.id,
    name: choice.suggestion.name,
    status: choice.suggestion.status,
    submittedText: choice.suggestion.name,
  };
}

export default function SubmissionTagInput({
  initialChoices,
  maxCount,
  onChange,
  onChoice,
  value = [],
}: Props) {
  const { message } = App.useApp();
  const [knownChoices, setKnownChoices] = useState(() => new Map(
    initialChoices.map((choice) => [tagValue(choice.tagId), choice]),
  ));
  const [searchValue, setSearchValue] = useState('');
  const [settledSearch, setSettledSearch] = useState('');
  const [suggestions, setSuggestions] = useState<Awaited<ReturnType<typeof suggestTags>>>([]);
  const [loading, setLoading] = useState(false);
  const requestSequence = useRef(0);

  useEffect(() => {
    setKnownChoices((current) => {
      const next = new Map(current);
      initialChoices.forEach((choice) => next.set(tagValue(choice.tagId), choice));
      return next;
    });
  }, [initialChoices]);

  useEffect(() => {
    const term = cleanTagInput(searchValue);
    const sequence = ++requestSequence.current;
    if (!term) {
      setSuggestions([]);
      setSettledSearch('');
      setLoading(false);
      return undefined;
    }
    setLoading(true);
    setSettledSearch('');
    const timer = window.setTimeout(() => {
      void suggestTags(term, 20)
        .then((next) => {
          if (sequence === requestSequence.current) {
            setSuggestions(next);
            setSettledSearch(term);
          }
        })
        .catch(() => {
          if (sequence === requestSequence.current) {
            setSuggestions([]);
            setSettledSearch(term);
            message.error('标签搜索失败，仍可按 Enter 直接添加');
          }
        })
        .finally(() => {
          if (sequence === requestSequence.current) {
            setLoading(false);
          }
        });
    }, 300);
    return () => window.clearTimeout(timer);
  }, [message, searchValue]);

  const choices = useMemo(() => (
    cleanTagInput(searchValue) === settledSearch
      ? buildTagSearchChoices(searchValue, suggestions)
      : []
  ), [searchValue, settledSearch, suggestions]);

  const options = useMemo<TagSelectOption[]>(() => choices.map((choice) => {
    if (choice.kind === 'create') {
      return {
        choice,
        label: `新建 ${choice.name} 标签`,
        value: choice.name,
      };
    }
    return {
      choice,
      label: choice.suggestion.status === 'PENDING'
        ? `${choice.suggestion.name}（待审核）`
        : choice.suggestion.name,
      value: tagValue(choice.suggestion.id),
    };
  }), [choices]);

  const rememberChoice = (choice: SubmissionTagChoice) => {
    const key = tagValue(choice.tagId);
    setKnownChoices((current) => new Map(current).set(key, choice));
    onChoice?.(choice);
  };

  const displayName = (entry: string): string => {
    if (!entry.startsWith(TAG_VALUE_PREFIX)) {
      return cleanTagInput(entry);
    }
    const choice = knownChoices.get(entry);
    if (!choice) {
      return entry;
    }
    if (choice.status === 'PENDING') {
      return `${choice.name}（待审核）`;
    }
    if (choice.status === 'MERGED') {
      return `${choice.name}（已合并）`;
    }
    if (choice.status === 'DISABLED') {
      return `${choice.name}（已停用）`;
    }
    return choice.name;
  };

  const comparableName = (entry: string): string => {
    if (!entry.startsWith(TAG_VALUE_PREFIX)) {
      return entry;
    }
    return knownChoices.get(entry)?.name ?? entry;
  };

  const addChoice = (choice: TagSearchChoice) => {
    const existing = choiceFromSearch(choice);
    const nextValue = choice.kind === 'existing'
      ? tagValue(choice.suggestion.id)
      : choice.name;
    const nextName = choice.kind === 'existing'
      ? choice.suggestion.name
      : choice.name;
    const duplicate = value.some((entry) => (
      normalizeTagTerm(comparableName(entry)) === normalizeTagTerm(nextName)
    ));
    if (!duplicate) {
      if (value.length >= maxCount) {
        message.warning(`每首歌曲最多添加 ${maxCount} 个标签`);
        return;
      }
      if (existing) {
        rememberChoice(existing);
      }
      onChange?.([...value, nextValue]);
    }
    setSearchValue('');
    setSuggestions([]);
    setSettledSearch('');
  };

  return (
    <Select<string[], TagSelectOption>
      allowClear
      labelRender={({ value: selectedValue }) => displayName(String(selectedValue))}
      loading={loading}
      maxCount={maxCount}
      maxTagTextLength={40}
      mode="multiple"
      notFoundContent={loading ? '搜索中…' : null}
      open={Boolean(cleanTagInput(searchValue))}
      options={options}
      placeholder="输入标签，按 Enter 添加"
      showSearch={{
        autoClearSearchValue: false,
        filterOption: false,
        onSearch: setSearchValue,
        searchValue,
      }}
      style={{ width: '100%' }}
      suffixIcon={null}
      value={value}
      onChange={(nextValues) => {
        onChange?.([...new Set(nextValues)].slice(0, maxCount));
        setSearchValue('');
        setSuggestions([]);
        setSettledSearch('');
      }}
      onInputKeyDown={(event) => {
        if (
          event.key !== 'Enter'
          || event.nativeEvent.isComposing
          || !cleanTagInput(searchValue)
        ) {
          return;
        }
        event.preventDefault();
        event.stopPropagation();
        const choice = tagChoiceForEnter(searchValue, suggestions);
        if (choice) {
          addChoice(choice);
        }
      }}
      onOpenChange={(open) => {
        if (!open) {
          setSearchValue('');
        }
      }}
      onSelect={(_, option) => {
        const existing = choiceFromSearch(option.choice);
        if (existing) {
          rememberChoice(existing);
        }
      }}
    />
  );
}
