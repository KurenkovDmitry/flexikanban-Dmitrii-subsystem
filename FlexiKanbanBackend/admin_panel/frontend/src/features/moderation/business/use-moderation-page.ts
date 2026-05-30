import { useEffect, useState } from 'react';

import {
  deleteModerationImage,
  deleteModerationTerm,
  fetchModerationImages,
  fetchModerationStates,
  fetchModerationTerms,
  upsertModerationImageFile,
  upsertModerationImage,
  upsertModerationTerm,
} from '../api/moderation-api';
import type { ModerationImage, ModerationState, ModerationTerm } from '../types/moderation.types';

/**
 * Keep moderation dictionary and blurred state review inside one dedicated page.
 */
export function useModerationPage(initialEodTime: string) {
  const [terms, setTerms] = useState<ModerationTerm[]>([]);
  const [images, setImages] = useState<ModerationImage[]>([]);
  const [states, setStates] = useState<ModerationState[]>([]);
  const [term, setTerm] = useState('');
  const [imageHash, setImageHash] = useState('');
  const [imageFile, setImageFile] = useState<File | null>(null);
  const [imageInputKey, setImageInputKey] = useState(0);
  const [severity, setSeverity] = useState<'hard' | 'soft'>('hard');
  const [blurEnabled, setBlurEnabled] = useState(true);
  const [eodTime, setEodTime] = useState(initialEodTime);
  const [status, setStatus] = useState(`Загрузка moderation. EOD: ${initialEodTime}.`);

  async function loadAll() {
    setStatus(`Загрузка moderation. EOD: ${eodTime}.`);
    try {
      const [termsPayload, imagesPayload, statesPayload] = await Promise.all([
        fetchModerationTerms(),
        fetchModerationImages(),
        fetchModerationStates(),
      ]);
      const imageItems = imagesPayload.images || imagesPayload.items || [];
      setTerms(termsPayload.terms || []);
      setImages(imageItems);
      setStates(statesPayload.items || []);
      setEodTime(termsPayload.eod_recheck_time || imagesPayload.eod_recheck_time || statesPayload.eod_recheck_time || eodTime);
      setStatus(`Терминов: ${termsPayload.terms.length}. Хешей: ${imageItems.length}. Полей: ${statesPayload.items.length}. EOD: ${termsPayload.eod_recheck_time || imagesPayload.eod_recheck_time || statesPayload.eod_recheck_time || eodTime}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить moderation.');
    }
  }

  useEffect(() => {
    void loadAll();
  }, []);

  async function submitTerm() {
    if (!term.trim()) {
      setStatus('Введите термин для модерации.');
      return;
    }

    setStatus('Сохранение термина...');
    try {
      const payload = await upsertModerationTerm({ term: term.trim(), severity });
      setTerm('');
      setSeverity('hard');
      setEodTime(payload.eod_recheck_time || eodTime);
      await loadAll();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось сохранить термин.');
    }
  }

  async function toggleSeverity(item: ModerationTerm) {
    const nextSeverity = item.severity === 'hard' ? 'soft' : 'hard';
    setStatus(`Переключение severity на ${nextSeverity}...`);
    try {
      await upsertModerationTerm({ term: item.term, severity: nextSeverity });
      await loadAll();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось изменить severity.');
    }
  }

  async function removeTerm(item: ModerationTerm) {
    if (!window.confirm(`Удалить термин ${item.normalized}?`)) {
      return;
    }

    setStatus(`Удаление ${item.normalized}...`);
    try {
      await deleteModerationTerm(item.normalized);
      await loadAll();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось удалить термин.');
    }
  }

  async function submitImageHash() {
    if (!imageHash.trim()) {
      setStatus('Введите hash изображения.');
      return;
    }

    setStatus('Сохранение hash изображения...');
    try {
      const payload = await upsertModerationImage({ hash: imageHash.trim() });
      setImageHash('');
      setEodTime(payload.eod_recheck_time || eodTime);
      if (payload.hashes?.length) {
        setStatus(`Сохранены hash: ${payload.hashes.join(', ')}`);
      }
      await loadAll();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось сохранить hash изображения.');
    }
  }

  async function submitImageFile() {
    if (!imageFile) {
      setStatus('Прикрепите изображение для модерации.');
      return;
    }

    setStatus(`Сохранение изображения ${imageFile.name}...`);
    try {
      const payload = await upsertModerationImageFile(imageFile);
      setImageFile(null);
      setImageInputKey((value) => value + 1);
      setEodTime(payload.eod_recheck_time || eodTime);
      if (payload.hashes?.length) {
        setStatus(`Из изображения сохранены hash: ${payload.hashes.join(', ')}`);
      }
      await loadAll();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось сохранить изображение в словарь.');
    }
  }

  async function removeImage(item: ModerationImage) {
    if (!window.confirm(`Удалить hash ${item.hash}?`)) {
      return;
    }

    setStatus(`Удаление ${item.hash}...`);
    try {
      await deleteModerationImage(item.hash);
      await loadAll();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось удалить hash изображения.');
    }
  }

  return {
    blurEnabled,
    eodTime,
    imageFile,
    imageInputKey,
    imageHash,
    images,
    removeImage,
    removeTerm,
    setBlurEnabled,
    setImageFile,
    setImageHash,
    setSeverity,
    setTerm,
    severity,
    states,
    status,
    submitImageFile,
    submitImageHash,
    submitTerm,
    term,
    terms,
    toggleSeverity,
  };
}
