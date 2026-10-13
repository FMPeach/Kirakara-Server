import { describe, expect, it } from 'vitest';
import {
  enqueueUpload,
  finishUpload,
  markUploadStarted,
  startNextUpload,
  updateUploadProgress,
} from '../src/features/assets/upload-queue';

function file(name: string): File {
  return new File([name], name);
}

describe('submission resource upload queue', () => {
  it('starts different resources in FIFO order', () => {
    const queued = enqueueUpload(
      enqueueUpload([], { id: 1, type: 'video', file: file('video.mp4') }),
      { id: 2, type: 'inst', file: file('inst.m4a') },
    );

    const first = startNextUpload(queued);
    expect(first.map((item) => [item.type, item.status])).toEqual([
      ['video', 'preparing'],
      ['inst', 'queued'],
    ]);
    const uploading = markUploadStarted(first, 1, first[0].file);
    expect(uploading[0].status).toBe('uploading');
    const second = startNextUpload(finishUpload(uploading, 1));
    expect(second.map((item) => [item.type, item.status])).toEqual([
      ['inst', 'preparing'],
    ]);
  });

  it('keeps the selected source filename after media preparation changes the container', () => {
    const queued = startNextUpload(enqueueUpload(
      [],
      { id: 1, type: 'vocal', file: file('original.aac') },
    ));
    const uploading = markUploadStarted(
      queued,
      1,
      new File(['prepared'], 'original.m4a', { type: 'audio/mp4' }),
    );

    expect(uploading[0].file.name).toBe('original.m4a');
    expect(uploading[0].sourceFilename).toBe('original.aac');
  });

  it('replaces a waiting file of the same resource type without moving its slot', () => {
    const firstVideo = enqueueUpload(
      [],
      { id: 1, type: 'video', file: file('old.mp4') },
    );
    const withAudio = enqueueUpload(
      firstVideo,
      { id: 2, type: 'inst', file: file('inst.m4a') },
    );
    const replaced = enqueueUpload(
      withAudio,
      { id: 3, type: 'video', file: file('new.mp4') },
    );

    expect(replaced.map((item) => [item.id, item.file.name])).toEqual([
      [3, 'new.mp4'],
      [2, 'inst.m4a'],
    ]);
  });

  it('keeps one queued successor when the same type is already uploading', () => {
    const active = startNextUpload(enqueueUpload(
      [],
      { id: 1, type: 'video', file: file('uploading.mp4') },
    ));
    const withSuccessor = enqueueUpload(
      active,
      { id: 2, type: 'video', file: file('next.mp4') },
    );
    const replacedSuccessor = enqueueUpload(
      withSuccessor,
      { id: 3, type: 'video', file: file('latest.mp4') },
    );

    expect(replacedSuccessor.map((item) => [item.id, item.status, item.file.name])).toEqual([
      [1, 'preparing', 'uploading.mp4'],
      [3, 'queued', 'latest.mp4'],
    ]);
  });

  it('keeps progress monotonic and removes a completed or failed item', () => {
    const active = startNextUpload(enqueueUpload(
      [],
      { id: 1, type: 'krl', file: file('lyrics.krl') },
    ));
    const progressed = updateUploadProgress(
      updateUploadProgress(active, 1, 65),
      1,
      20,
    );

    expect(progressed[0].progress).toBe(65);
    expect(finishUpload(progressed, 1)).toEqual([]);
  });
});
