// ==UserScript==
// @name         Order Filter + Logistics + Guangdong Address Export
// @namespace    codex-local
// @version      5.3.11
// @description  Desktop province/hour filters, quick shipped view, logistics copy, photo export, single-order photo export, and Guangdong address preview/export.
// @match        http://yzwadmin.youjixin.asia/admin123/*
// @match        https://yzwadmin.youjixin.asia/admin123/*
// @require      https://cdn.jsdelivr.net/npm/xlsx-js-style@1.2.0/dist/xlsx.bundle.js
// @run-at       document-start
// @grant        unsafeWindow
// @grant        GM_download
// @grant        GM_setClipboard
// @connect      youxinupload.oss-cn-beijing.aliyuncs.com
// @connect      youxinapi.oss-cn-beijing.aliyuncs.com
// @connect      *
// ==/UserScript==

(function () {
  'use strict';

  const TARGET_PROVINCE = '\u5e7f\u4e1c\u7701';
  const LIST_PATH = '/order/lists';
  const BYPASS_PARAM = '__codex_filter_passthrough';
  const FETCH_PAGE_SIZE = 500;
  const SOURCE_FETCH_CONCURRENCY = 4;
  const QUICK_SHIPPED_WINDOW_MS = 48 * 60 * 60 * 1000;
  const QUICK_SHIPPED_BUTTON_ID = 'codex-quick-shipped-button';
  const ADDRESS_EXPORT_BUTTON_ID = 'codex-export-gd-shipped-addresses';
  const ADDRESS_EXPORT_DIALOG_ID = 'codex-gd-address-export-dialog';
  const ADDRESS_EXPORT_STYLE_ID = 'codex-gd-address-export-dialog-style';
  const SINGLE_PHOTO_EXPORT_BUTTON_ID = 'codex-export-single-order-photos';
  const SINGLE_PHOTO_EXPORT_SESSION_KEY = 'codex_single_photo_exported_orders';
  const ADDRESS_DETAIL_CONCURRENCY = 6;
  const CACHE_TTL_MS = 3 * 60 * 1000;
  const MAX_SOURCE_PAGES = 300;
  const REQUEST_TIMEOUT_MS = 15 * 1000;
  const MOBILE_MAX_WIDTH = 768;
  const SCRIPT_VERSION = '5.3.11';
  const ADDRESS_EXPORT_SENDER_ADDRESS = '\u5e7f\u4e1c\u7701\u5e7f\u5dde\u5e02\u6d77\u73e0\u533a\u65b0\u6566\u8def36\u53f7';
  const ADDRESS_EXPORT_SENDER_NAME_PHONE = '黎明13538883796';
  const POSTAL_ADDRESS_EXPORT_PHONE = '13710016263';
  const ADDRESS_EXPORT_OPTIONS_KEY = 'codex_gd_address_export_options';
  const ADDRESS_SHIPPED_FILTERS = [
    { orderStatus: '3', statusName: '' },
    { orderStatus: '', statusName: '\u5df2\u53d1\u8d27' }
  ];
  const ADDRESS_RECEIVED_FILTER = { orderStatus: '5', statusName: '' };
  const STALE_FILTER_REQUEST = 'STALE_FILTER_REQUEST';
  const NATIVE_STATUS_BYPASS = new Set(['3', '5']);
  const NATIVE_STATUS_NAME_BYPASS = new Set(['\u5df2\u53d1\u8d27', '\u5df2\u5b8c\u6210']);

  const PROVINCE_KEY = 'codex_order_filter_province_mode';
  const START_KEY = 'codex_order_filter_start_hour';
  const END_KEY = 'codex_order_filter_end_hour';
  const pageWindow = typeof unsafeWindow !== 'undefined' ? unsafeWindow : window;
  const nativeFetch = pageWindow.fetch ? pageWindow.fetch.bind(pageWindow) : null;
  const NativeXHR = pageWindow.XMLHttpRequest;
  const NativeAbortController = pageWindow.AbortController || window.AbortController;
  const cache = new Map();
  const activeFilterControllers = new Set();

  let panel = null;
  let provinceSelect = null;
  let startInput = null;
  let endInput = null;
  let exportButton = null;
  let addressExportButton = null;
  let statText = null;
  let lastStatus = '\u7b49\u5f85\u8ba2\u5355\u5217\u8868\u52a0\u8f7d...';
  let refreshTimer = null;
  let mobileTuneTimer = null;
  let latestListRequest = null;
  let exportRunning = false;
  let addressExportRunning = false;
  let singlePhotoExportRunning = false;
  let filterGeneration = 0;
  let activeScanGeneration = null;
  let quickShippedRange = null;
  let quickShippedNativeClick = false;

  if (!localStorage.getItem(PROVINCE_KEY)) {
    localStorage.setItem(PROVINCE_KEY, 'gd');
  }

  function normalizeText(value) {
    return String(value || '').replace(/\s+/g, '').trim();
  }

  function inputUrl(input) {
    if (typeof input === 'string') {
      return input;
    }
    if (input && typeof input.href === 'string') {
      return input.href;
    }
    if (input && typeof input.url === 'string') {
      return input.url;
    }
    return '';
  }

  function parseUrl(url) {
    try {
      return new URL(url, window.location.href);
    } catch (error) {
      return null;
    }
  }

  function isOrderListUrl(url) {
    const parsed = parseUrl(url);
    return Boolean(
      parsed &&
      parsed.pathname === LIST_PATH &&
      !parsed.searchParams.has(BYPASS_PARAM) &&
      !shouldBypassNativeStatus(parsed)
    );
  }

  function shouldBypassNativeStatus(parsed) {
    const status = parsed.searchParams.get('order_status') || '';
    const statusName = normalizeText(parsed.searchParams.get('status_name') || '');
    const isShipped = status === '3' || statusName === '\u5df2\u53d1\u8d27';
    if (quickShippedRange && isShipped) {
      return false;
    }
    return NATIVE_STATUS_BYPASS.has(status) || NATIVE_STATUS_NAME_BYPASS.has(statusName);
  }

  function pageParams(url) {
    const parsed = parseUrl(url);
    const pageNo = Math.max(1, parseInt(parsed.searchParams.get('page_no') || '1', 10) || 1);
    const pageSize = Math.max(1, parseInt(parsed.searchParams.get('page_size') || '15', 10) || 15);
    return { pageNo, pageSize };
  }

  function currentFilters() {
    const savedProvinceMode = localStorage.getItem(PROVINCE_KEY);
    const provinceMode = savedProvinceMode === 'not_gd' ? 'not_gd' : 'gd';
    return {
      provinceMode,
      startHour: normalizeHourValue(localStorage.getItem(START_KEY) || ''),
      endHour: normalizeHourValue(localStorage.getItem(END_KEY) || ''),
      quickStartMs: quickShippedRange ? quickShippedRange.startMs : null,
      quickEndMs: quickShippedRange ? quickShippedRange.endMs : null
    };
  }

  function activateQuickShippedFilter(endMs) {
    const safeEndMs = Number.isFinite(Number(endMs)) ? Number(endMs) : Date.now();
    quickShippedRange = {
      startMs: safeEndMs - QUICK_SHIPPED_WINDOW_MS,
      endMs: safeEndMs
    };
    clearFilterCache();
  }

  function deactivateQuickShippedFilter() {
    const wasActive = Boolean(quickShippedRange);
    quickShippedRange = null;
    quickShippedNativeClick = false;
    return wasActive;
  }

  function cacheKey(url) {
    const parsed = parseUrl(url);
    const filters = currentFilters();

    parsed.searchParams.delete('page_no');
    parsed.searchParams.delete('page_size');
    parsed.searchParams.delete(BYPASS_PARAM);
    parsed.searchParams.delete('_');

    const sortedParams = Array.from(parsed.searchParams.entries())
      .sort(([aKey, aValue], [bKey, bValue]) => {
        if (aKey === bKey) {
          return aValue.localeCompare(bValue);
        }
        return aKey.localeCompare(bKey);
      });

    const stableParams = new URLSearchParams();
    sortedParams.forEach(([key, value]) => stableParams.append(key, value));
    stableParams.set('__province_mode', filters.provinceMode);
    stableParams.set('__start_hour', filters.startHour);
    stableParams.set('__end_hour', filters.endHour);
    stableParams.set('__quick_shipped_start', filters.quickStartMs === null ? '' : String(filters.quickStartMs));
    stableParams.set('__quick_shipped_end', filters.quickEndMs === null ? '' : String(filters.quickEndMs));

    return `${parsed.origin}${parsed.pathname}?${stableParams.toString()}`;
  }

  function sourceUrl(originalUrl, pageNo) {
    const parsed = parseUrl(originalUrl);
    parsed.searchParams.set('page_no', String(pageNo));
    parsed.searchParams.set('page_size', String(FETCH_PAGE_SIZE));
    parsed.searchParams.set(BYPASS_PARAM, '1');
    parsed.searchParams.set('_', String(Date.now()));
    return parsed.href;
  }

  function mergeFetchHeaders(input, init) {
    const headers = new Headers();

    if (input && typeof input === 'object' && input.headers) {
      new Headers(input.headers).forEach((value, key) => headers.set(key, value));
    }

    if (init && init.headers) {
      new Headers(init.headers).forEach((value, key) => headers.set(key, value));
    }

    return headers;
  }

  function xhrHeadersToHeaders(headersObject) {
    const headers = new Headers();
    Object.keys(headersObject || {}).forEach((key) => {
      headers.set(key, headersObject[key]);
    });
    return headers;
  }

  function tokenFromStorageValue(value) {
    const text = String(value || '').trim();
    if (!text) {
      return '';
    }
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === 'object' && typeof parsed.value === 'string') {
        return parsed.value.replace(/^Bearer\s+/i, '').trim();
      }
    } catch (error) {
      // Plain token values are valid too.
    }
    return text.replace(/^Bearer\s+/i, '').trim();
  }

  function tokenFromStorageObject(storage) {
    if (!storage) {
      return '';
    }

    const directKeys = ['token', 'Token', 'admin_token', 'adminToken', 'Authorization', 'authorization'];
    for (const key of directKeys) {
      try {
        const value = storage.getItem(key);
        if (value && String(value).trim()) {
          return tokenFromStorageValue(value);
        }
      } catch (error) {
        // Ignore storage access errors.
      }
    }

    try {
      for (let index = 0; index < storage.length; index += 1) {
        const key = storage.key(index);
        if (!key || !/token/i.test(key)) {
          continue;
        }
        const value = storage.getItem(key);
        if (value && String(value).trim()) {
          return tokenFromStorageValue(value);
        }
      }
    } catch (error) {
      // Ignore storage access errors.
    }
    return '';
  }

  function currentAuthToken() {
    return tokenFromStorageObject(localStorage) || tokenFromStorageObject(sessionStorage);
  }

  function withAuthHeaders(headers) {
    const result = new Headers(headers || {});
    if (!result.has('token')) {
      const token = currentAuthToken();
      if (token) {
        result.set('token', token);
      }
    }
    return result;
  }

  function provinceOf(row) {
    return normalizeText(
      row.area_province ||
      row.province ||
      (row.addressInfo && (row.addressInfo.area_province || row.addressInfo.province))
    );
  }

  function priceOf(row) {
    const price = Number(row.price);
    return Number.isFinite(price) ? price : 0;
  }

  function parseDateTime(value) {
    const text = String(value || '').trim();
    const match = text.match(/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2})(?::(\d{2})(?::(\d{2}))?)?)?/);
    if (!match) {
      return null;
    }
    const year = Number(match[1]);
    const month = Number(match[2]) - 1;
    const day = Number(match[3]);
    const hour = Number(match[4] || 0);
    const minute = Number(match[5] || 0);
    const second = Number(match[6] || 0);
    return new Date(year, month, day, hour, minute, second).getTime();
  }

  function normalizeHourValue(value) {
    const text = String(value || '').trim();
    if (!text) {
      return '';
    }
    const match = text.match(/^(\d{4}-\d{2}-\d{2})[ T](\d{2})/);
    return match ? `${match[1]}T${match[2]}:00` : '';
  }

  function hourStartMs(value) {
    const normalized = normalizeHourValue(value);
    return normalized ? parseDateTime(normalized.replace('T', ' ')) : null;
  }

  function hourEndMs(value) {
    const start = hourStartMs(value);
    return start === null ? null : start + 60 * 60 * 1000 - 1;
  }

  function rowMatches(row, filters) {
    const province = provinceOf(row);
    if (filters.provinceMode === 'gd' && province !== TARGET_PROVINCE) {
      return false;
    }
    if (filters.provinceMode === 'not_gd' && province === TARGET_PROVINCE) {
      return false;
    }

    const createdAt = parseDateTime(row.create_time);
    if (createdAt === null) {
      return false;
    }

    const startMs = filters.quickStartMs === null ? hourStartMs(filters.startHour) : filters.quickStartMs;
    const endMs = filters.quickEndMs === null ? hourEndMs(filters.endHour) : filters.quickEndMs;

    if (startMs !== null && createdAt < startMs) {
      return false;
    }
    if (endMs !== null && createdAt > endMs) {
      return false;
    }
    return true;
  }

  function isPostcardOrder(order) {
    return order && (
      order.order_type === 'card' ||
      [order.order_name, order.order_type].some((value) => String(value || '').includes('\u660e\u4fe1\u7247'))
    );
  }

  function normalizeAddressExportOptions(options) {
    return {
      includePostcard: Boolean(options && options.includePostcard)
    };
  }

  function loadAddressExportOptions() {
    const defaults = { includePostcard: true };
    try {
      const saved = JSON.parse(localStorage.getItem(ADDRESS_EXPORT_OPTIONS_KEY) || '');
      const stored = saved && typeof saved === 'object' ? saved : {};
      return {
        includePostcard: stored.includePostcard === undefined ? defaults.includePostcard : stored.includePostcard !== false
      };
    } catch (error) {
      return defaults;
    }
  }

  function saveAddressExportOptions(options) {
    const normalized = normalizeAddressExportOptions(options);
    localStorage.setItem(ADDRESS_EXPORT_OPTIONS_KEY, JSON.stringify(normalized));
    return normalized;
  }

  function addressOrderCategory(detail) {
    if (isPostcardOrder(detail)) {
      return 'postcard';
    }
    return isExpressPostageOrder(detail) ? 'registered' : 'plain';
  }

  function addressCategoryEnabled(category, options) {
    const normalized = normalizeAddressExportOptions(options);
    return category === 'registered' ||
      (category === 'postcard' && normalized.includePostcard);
  }

  function addressShippedFilterUrl(shippedFilter, trackingNumber = '') {
    const params = new URLSearchParams({
      page_no: '1',
      page_size: String(FETCH_PAGE_SIZE),
      out_delive_no: normalizeText(trackingNumber),
      order_status: shippedFilter.orderStatus,
      status_name: shippedFilter.statusName
    });
    return `/order/lists?${params.toString()}`;
  }

  function isShippedAddressOrder(order) {
    const status = normalizeText(order && (order.order_status || order.status || order.status_name || order.statusName));
    return !status || status === '3' || status === '\u5df2\u53d1\u8d27';
  }

  function isReceivedAddressOrder(order) {
    const status = normalizeText(order && (order.order_status || order.status || order.status_name || order.statusName));
    return status === '5' || status === '\u5df2\u6536\u8d27' || status === '\u5df2\u5b8c\u6210';
  }

  function isAddressExportOrder(order) {
    return isShippedAddressOrder(order) || isReceivedAddressOrder(order);
  }

  function addressListMatch(order, startMs, endMs, options) {
    const normalized = normalizeAddressExportOptions(options);
    const createdAt = parseDateTime(order && order.create_time);
    return Boolean(
      order &&
      isShippedAddressOrder(order) &&
      provinceOf(order) === TARGET_PROVINCE &&
      createdAt !== null &&
      createdAt >= startMs &&
      createdAt <= endMs &&
      (!isPostcardOrder(order) || normalized.includePostcard)
    );
  }

  function receivedAddressListMatch(order, startMs, endMs, options) {
    const normalized = normalizeAddressExportOptions(options);
    const createdAt = parseDateTime(order && order.create_time);
    return Boolean(
      order &&
      isReceivedAddressOrder(order) &&
      provinceOf(order) === TARGET_PROVINCE &&
      createdAt !== null &&
      createdAt >= startMs &&
      createdAt <= endMs &&
      (!isPostcardOrder(order) || normalized.includePostcard)
    );
  }

  function collectTaggedText(value, key, output, seen, inheritedTag) {
    if (value === null || value === undefined) {
      return;
    }
    const tagged = Boolean(inheritedTag || /(\u90ae\u8d39|\u90ae\u5bc4|\u5feb\u9012|\u8d39\u7528|express|postage|shipping|delivery|freight|fee|mail)/i.test(String(key || '')));
    if (typeof value === 'string' || typeof value === 'number') {
      if (tagged) {
        output.push(String(value));
      }
      return;
    }
    if (typeof value !== 'object') {
      return;
    }
    if (seen.has(value)) {
      return;
    }
    seen.add(value);
    if (Array.isArray(value)) {
      value.forEach((item) => collectTaggedText(item, key, output, seen, tagged));
      return;
    }
    Object.entries(value).forEach(([childKey, childValue]) => {
      collectTaggedText(childValue, childKey, output, seen, tagged);
    });
  }

  function isExpressPostageOrder(detail) {
    const values = [];
    collectTaggedText(detail, '', values, new Set());
    return !values.some((value) => normalizeText(value).includes('\u5e73\u4fe1'));
  }

  function addressOrderTime(order) {
    return parseDateTime(order && order.create_time) || 0;
  }

  function compareAddressOrders(left, right) {
    const timeDifference = addressOrderTime(left) - addressOrderTime(right);
    return timeDifference || Number(left && left.id || 0) - Number(right && right.id || 0);
  }

  function addressCategoryRank(category) {
    return category === 'postcard' ? 0 : category === 'registered' ? 1 : 2;
  }

  function compareAddressItems(left, right) {
    const categoryDifference = addressCategoryRank(left.category) - addressCategoryRank(right.category);
    if (categoryDifference) {
      return categoryDifference;
    }
    const timeDifference = left.createTime - right.createTime;
    return timeDifference || Number(left.orderId || 0) - Number(right.orderId || 0);
  }

  function addressSummaryText(items) {
    const counts = { registered: 0, postcard: 0, plain: 0 };
    (items || []).forEach((item) => {
      const category = Array.isArray(item) ? 'registered' : item && item.category;
      if (Object.prototype.hasOwnProperty.call(counts, category)) {
        counts[category] += 1;
      }
    });
    return `共${(items || []).length}单，其中${counts.registered}单挂号信，${counts.postcard}单明信片，${counts.plain}单平信`;
  }

  function validAddressTracking(value) {
    const text = String(value || '').trim();
    return /^[A-Za-z0-9]+$/.test(text) && !text.includes('\u5e73\u4fe1');
  }

  function addressTrackingHighlightRange(value) {
    const text = String(value || '').trim();
    const start = text.length - 7;
    const end = text.length - 2;
    return start >= 0 && /^\d{5}$/.test(text.slice(start, end)) ? [start, end] : null;
  }

  function writeAddressExcel(rows) {
    if (typeof XLSX === 'undefined') {
      throw new Error('\u0045\u0078\u0063\u0065\u006c \u7ec4\u4ef6\u52a0\u8f7d\u5931\u8d25\uff0c\u8bf7\u5237\u65b0\u9875\u9762\u540e\u91cd\u8bd5');
    }
    const numberedRows = [
      ['', '\u6536\u4ef6\u4eba\u5730\u5740', '\u6536\u4ef6\u4eba\u59d3\u540d', '\u5bc4\u4ef6\u4eba\u5730\u5740', '\u5bc4\u4ef6\u4eba\u59d3\u540d\u7535\u8bdd', '\u6302\u53f7\u4fe1\u90ae\u4ef6\u53f7\u7801'],
      ...rows.map((row, index) => [index + 1, ...row])
    ];
    const sheet = XLSX.utils.aoa_to_sheet(numberedRows);
    sheet['!cols'] = [{ wch: 8 }, { wch: 70 }, { wch: 14 }, { wch: 36 }, { wch: 22 }, { wch: 22 }];
    sheet['!rows'] = Array.from({ length: rows.length + 1 }, () => ({ hpt: 20 }));
    const thin = { style: 'thin', color: { rgb: '000000' } };
    const cellStyle = {
      font: { bold: true, name: '\u5b8b\u4f53', sz: 12 },
      border: { top: thin, bottom: thin, left: thin, right: thin }
    };
    const range = sheet['!ref'] ? XLSX.utils.decode_range(sheet['!ref']) : null;
    if (range) {
      for (let r = range.s.r; r <= range.e.r; r += 1) {
        for (let c = range.s.c; c <= range.e.c; c += 1) {
          const addr = XLSX.utils.encode_cell({ r, c });
          if (!sheet[addr]) sheet[addr] = { v: '', t: 's' };
          sheet[addr].s = cellStyle;
        }
      }
    }
    const workbook = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(workbook, sheet, '\u5e7f\u4e1c\u5df2\u53d1\u8d27\u5730\u5740');
    const today = new Date();
    XLSX.writeFile(
      workbook,
      `${today.getFullYear()}年${today.getMonth() + 1}月${today.getDate()}日.xlsx`,
      { compression: true }
    );
  }

  function writePostalAddressExcel(rows) {
    if (typeof XLSX === 'undefined') {
      throw new Error('\u0045\u0078\u0063\u0065\u006c \u7ec4\u4ef6\u52a0\u8f7d\u5931\u8d25\uff0c\u8bf7\u5237\u65b0\u9875\u9762\u540e\u91cd\u8bd5');
    }
    const postalRows = [
      ['\u59d3\u540d', '\u624b\u673a\u53f7', '\u8be6\u7ec6\u5730\u5740'],
      ...rows.map((row) => [
        String(row[1] || '').trim(),
        POSTAL_ADDRESS_EXPORT_PHONE,
        String(row[0] || '').trim()
      ])
    ];
    const sheet = XLSX.utils.aoa_to_sheet(postalRows);
    sheet['!cols'] = [{ wch: 16 }, { wch: 16 }, { wch: 64 }];
    const headerStyle = {
      fill: { patternType: 'solid', fgColor: { rgb: 'C0C0C0' } },
      font: { bold: true, name: '\u5b8b\u4f53', sz: 12 }
    };
    ['A1', 'B1', 'C1'].forEach((addr) => {
      if (sheet[addr]) {
        sheet[addr].s = headerStyle;
      }
    });
    for (let r = 1; r < postalRows.length; r += 1) {
      const phoneAddr = XLSX.utils.encode_cell({ r, c: 1 });
      if (sheet[phoneAddr]) {
        sheet[phoneAddr].t = 's';
      }
    }
    const workbook = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(workbook, sheet, '\u5730\u5740\u4fe1\u606f\u5f55\u5165');
    const today = new Date();
    XLSX.writeFile(
      workbook,
      `\u90ae\u653f${today.getFullYear()}\u5e74${today.getMonth() + 1}\u6708${today.getDate()}\u65e5.xls`,
      { bookType: 'biff8' }
    );
  }

  function pageSlice(items, pageNo, pageSize) {
    const start = (pageNo - 1) * pageSize;
    return items.slice(start, start + pageSize);
  }

  function moneyText(value) {
    return `\u00a5${Number(value || 0).toFixed(2)}`;
  }

  function delay(ms) {
    return new Promise((resolve) => window.setTimeout(resolve, ms));
  }

  function safeFilePart(value, fallback) {
    const text = String(value || '').trim() || fallback || '\u672a\u547d\u540d';
    return text
      .replace(/[\\/:*?"<>|]/g, '_')
      .replace(/\s+/g, '')
      .replace(/[.。]+$/g, '')
      .slice(0, 80) || fallback || '\u672a\u547d\u540d';
  }

  function formatOrderTimeForName(value) {
    const text = String(value || '').trim();
    const match = text.match(/^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})(?::(\d{2}))?/);
    if (!match) {
      return safeFilePart(text || String(Date.now()), '\u672a\u77e5\u65f6\u95f4');
    }
    return `${match[1]}${match[2]}${match[3]}-${match[4]}${match[5]}${match[6] || '00'}`;
  }

  function extensionFromUrl(url) {
    try {
      const parsed = new URL(url, window.location.href);
      const pathname = parsed.pathname.toLowerCase();
      const match = pathname.match(/\.([a-z0-9]{2,5})$/);
      if (match) {
        return match[1] === 'jpeg' ? 'jpg' : match[1];
      }
    } catch (error) {
      // Fall through to jpg.
    }
    return 'jpg';
  }

  function photoFileName(order, photoIndex, photoUrl) {
    const address = order.addressInfo || {};
    const orderTime = formatOrderTimeForName(order.create_time || order.row_create_time);
    const sender = safeFilePart(address.name || order.sender_name || order.name, '\u5bc4\u4ef6\u4eba');
    const receiver = safeFilePart(address.re_name || order.receiver_name || order.re_name, '\u6536\u4ef6\u4eba');
    const ext = extensionFromUrl(photoUrl);
    return `${orderTime}-${sender}-${receiver}-${photoIndex + 1}.${ext}`;
  }

  function imageUrlsFromDetail(detail) {
    const imgInfo = detail && detail.imgInfo ? detail.imgInfo : {};
    const urls = [];
    ['img', 'write', 'photo', 'color', 'card'].forEach((key) => {
      const value = imgInfo[key];
      if (Array.isArray(value)) {
        value.filter(Boolean).forEach((url) => urls.push(url));
      } else if (typeof value === 'string' && value.trim()) {
        urls.push(value.trim());
      }
    });
    return urls;
  }

  function detailUrl(id) {
    return `/order/detail?id=${encodeURIComponent(id)}`;
  }

  async function fetchOrderDetail(id, headers) {
    const { json } = await fetchJson(detailUrl(id), withAuthHeaders(headers));
    if (!json || json.code !== 1 || !json.data) {
      throw new Error(`\u8ba2\u5355 ${id} \u8be6\u60c5\u8bfb\u53d6\u5931\u8d25`);
    }
    return json.data;
  }

  function isPreparedOrder(row) {
    return row && row.status_name === '\u51c6\u5907\u4e2d';
  }

  function updateExportStatus(text) {
    if (exportButton) {
      exportButton.textContent = text;
    }
    setStatus(text);
  }

  function triggerBareDownload(url, filename) {
    if (typeof GM_download === 'function') {
      return new Promise((resolve, reject) => {
        GM_download({
          url,
          name: filename,
          saveAs: false,
          onload: resolve,
          onerror: reject,
          ontimeout: reject
        });
      });
    }

    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = filename;
    anchor.rel = 'noopener';
    anchor.style.display = 'none';
    document.body.appendChild(anchor);
    anchor.click();
    window.setTimeout(() => anchor.remove(), 1000);
    return Promise.resolve();
  }

  function setStatus(text) {
    lastStatus = text;
    if (statText) {
      statText.textContent = text;
    }
  }

  function clearFilterCache() {
    filterGeneration += 1;
    activeScanGeneration = null;
    activeFilterControllers.forEach((controller) => {
      try {
        controller.abort();
      } catch (error) {
        // Ignore abort failures from browser-specific controller implementations.
      }
    });
    activeFilterControllers.clear();
    cache.clear();
  }

  function stopActiveScanBeforeNewListRequest() {
    if (activeScanGeneration !== null || activeFilterControllers.size) {
      clearFilterCache();
    }
  }

  function updateControlValues() {
    if (!panel) {
      return;
    }
    const filters = currentFilters();
    provinceSelect.value = filters.provinceMode;
    startInput.value = filters.startHour;
    endInput.value = filters.endHour;
    statText.textContent = lastStatus;
  }

  function saveControls() {
    localStorage.setItem(PROVINCE_KEY, provinceSelect.value === 'not_gd' ? 'not_gd' : 'gd');
    const startHour = normalizeHourValue(startInput.value);
    const endHour = normalizeHourValue(endInput.value);
    startInput.value = startHour;
    endInput.value = endHour;

    if (startHour) {
      localStorage.setItem(START_KEY, startHour);
    } else {
      localStorage.removeItem(START_KEY);
    }
    if (endHour) {
      localStorage.setItem(END_KEY, endHour);
    } else {
      localStorage.removeItem(END_KEY);
    }
  }

  function resetControls() {
    localStorage.setItem(PROVINCE_KEY, 'gd');
    localStorage.removeItem(START_KEY);
    localStorage.removeItem(END_KEY);
    updateControlValues();
    clearFilterCache();
    setStatus('\u5df2\u91cd\u7f6e\u4e3a\u5e7f\u4e1c\u7701 / \u5168\u90e8\u65f6\u95f4');
  }

  function findButtonByText(text) {
    return Array.from(document.querySelectorAll('button'))
      .find((button) => normalizeText(button.textContent) === text);
  }

  function mountSingleOrderPhotoButton() {
    const existing = document.getElementById(SINGLE_PHOTO_EXPORT_BUTTON_ID);
    if (!isOrderDetailPage()) {
      existing?.remove();
      return;
    }
    if (!document.body || existing) {
      return;
    }

    const envelopeButton = findButtonByText('\u6dfb\u52a0\u56de\u4fe1\u4fe1\u5c01');
    if (!envelopeButton || !envelopeButton.parentElement) {
      return;
    }

    const button = document.createElement('button');
    button.id = SINGLE_PHOTO_EXPORT_BUTTON_ID;
    button.type = 'button';
    button.className = `${envelopeButton.className} codex-single-photo-export-button`;
    button.textContent = '\u5bfc\u51fa\u672c\u5355\u6240\u6709\u56fe\u7247';
    button.title = '\u5bfc\u51fa\u5f53\u524d\u8ba2\u5355\u7684\u6240\u6709\u56fe\u7247';
    if (isSinglePhotoExported(currentOrderId())) {
      button.classList.add('codex-single-photo-export-complete');
    }
    button.addEventListener('click', () => exportCurrentOrderPhotos(button));
    envelopeButton.parentElement.insertBefore(button, envelopeButton);
  }

  function findNativeShippedButton() {
    return Array.from(document.querySelectorAll('button'))
      .find((button) => normalizeText(button.textContent).startsWith('\u5df2\u53d1\u8d27\u3010'));
  }

  function mountQuickShippedButton() {
    if (!isOrderPage()) {
      deactivateQuickShippedFilter();
      document.getElementById(QUICK_SHIPPED_BUTTON_ID)?.remove();
      return;
    }
    if (!document.body || document.getElementById(QUICK_SHIPPED_BUTTON_ID)) {
      return;
    }
    const shippedButton = findNativeShippedButton();
    if (!shippedButton || !shippedButton.parentElement) {
      return;
    }

    const button = document.createElement('button');
    button.id = QUICK_SHIPPED_BUTTON_ID;
    button.type = 'button';
    button.className = shippedButton.className;
    button.textContent = '\u8fd1\u4e24\u5929\u5df2\u53d1\u8d27';
    button.title = '\u6309\u70b9\u51fb\u65f6\u523b\u5411\u524d 48 \u5c0f\u65f6\uff0c\u4e0d\u4f7f\u7528\u4e0a\u65b9\u65f6\u95f4\u6761\u4ef6';
    button.addEventListener('click', () => {
      activateQuickShippedFilter(Date.now());
      setStatus('\u6b63\u5728\u7b5b\u9009\u8fd1 48 \u5c0f\u65f6\u5df2\u53d1\u8d27\u8ba2\u5355...');
      quickShippedNativeClick = true;
      shippedButton.click();
    });
    shippedButton.parentElement.insertBefore(button, shippedButton.nextSibling);
  }

  function isButtonBusy(button) {
    return Boolean(
      button.disabled ||
      button.getAttribute('aria-disabled') === 'true' ||
      button.classList.contains('is-disabled') ||
      button.classList.contains('is-loading')
    );
  }

  function clickQueryButtonWhenReady(attempt, generation) {
    if (generation !== filterGeneration) {
      return;
    }
    const queryButton = findButtonByText('\u67e5\u8be2');
    if (!queryButton) {
      window.location.reload();
      return;
    }
    if (isButtonBusy(queryButton) && attempt < 15) {
      window.setTimeout(() => clickQueryButtonWhenReady(attempt + 1, generation), 100);
      return;
    }
    queryButton.click();
  }

  function mountVersionBadge() {
    if (!isOrderPage() || !document.body) {
      const staleBadge = document.getElementById('codex-version-badge');
      if (staleBadge) {
        staleBadge.remove();
      }
      return;
    }
    if (document.getElementById('codex-version-badge')) {
      return;
    }

    const resetButton = findButtonByText('\u91cd\u7f6e');
    if (!resetButton || !resetButton.parentElement) {
      return;
    }

    const badge = document.createElement('span');
    badge.id = 'codex-version-badge';
    badge.className = 'codex-version-badge';
    badge.textContent = `v${SCRIPT_VERSION}`;
    badge.title = `Guangdong order filter v${SCRIPT_VERSION}`;

    if (resetButton.nextSibling) {
      resetButton.parentElement.insertBefore(badge, resetButton.nextSibling);
    } else {
      resetButton.parentElement.appendChild(badge);
    }
  }

  function triggerRefresh() {
    clearTimeout(refreshTimer);
    clearFilterCache();
    const refreshGeneration = filterGeneration;
    setStatus('\u6b63\u5728\u6309\u65b0\u6761\u4ef6\u7edf\u8ba1...');

    refreshTimer = window.setTimeout(() => {
      clickQueryButtonWhenReady(0, refreshGeneration);
    }, 120);
  }

  function stopScanForControlEdit() {
    clearTimeout(refreshTimer);
    clearFilterCache();
    setStatus('\u67e5\u8be2\u6761\u4ef6\u5df2\u4fee\u6539\uff0c\u65e7\u626b\u63cf\u5df2\u7ec8\u6b62');
  }

  function isOrderPage() {
    return /\/admin123\/finance\/order(?:$|[/?#])/.test(window.location.href);
  }

  async function fetchWithTimeout(url, options, generation) {
    if (!NativeAbortController) {
      return nativeFetch(url, options);
    }
    const controller = new NativeAbortController();
    const shouldTrack = typeof generation === 'number';
    if (shouldTrack) {
      activeFilterControllers.add(controller);
    }
    const timer = window.setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
    try {
      return await nativeFetch(url, Object.assign({}, options, { signal: controller.signal }));
    } catch (error) {
      if (error && error.name === 'AbortError') {
        if (shouldTrack && generation !== filterGeneration) {
          throw staleFilterError();
        }
        throw new Error('\u8ba2\u5355\u63a5\u53e3\u8bf7\u6c42\u8d85\u65f6\uff0c\u8bf7\u91cd\u8bd5');
      }
      throw error;
    } finally {
      if (shouldTrack) {
        activeFilterControllers.delete(controller);
      }
      window.clearTimeout(timer);
    }
  }

  async function fetchJson(url, headers, generation) {
    const response = await fetchWithTimeout(url, {
      method: 'GET',
      headers: withAuthHeaders(headers),
      credentials: 'include',
      cache: 'no-store'
    }, generation);
    const text = await response.text();
    return {
      response,
      json: JSON.parse(text)
    };
  }

  function freshEntry(key) {
    const existing = cache.get(key);
    if (existing && Date.now() - existing.createdAt < CACHE_TTL_MS) {
      return existing;
    }

    const entry = {
      createdAt: Date.now(),
      promise: null,
      filteredRows: [],
      totalAmount: 0,
      sourceCount: 0,
      sourcePages: 0,
      template: null
    };
    cache.set(key, entry);
    return entry;
  }

  function staleFilterError() {
    return new Error(STALE_FILTER_REQUEST);
  }

  function isStaleFilterError(error) {
    return error && error.message === STALE_FILTER_REQUEST;
  }

  function staleFetchAbortError() {
    try {
      return new DOMException('\u65e7\u7b5b\u9009\u8bf7\u6c42\u5df2\u53d6\u6d88', 'AbortError');
    } catch (error) {
      const abortError = new Error('\u65e7\u7b5b\u9009\u8bf7\u6c42\u5df2\u53d6\u6d88');
      abortError.name = 'AbortError';
      return abortError;
    }
  }

  async function collectFilteredRows(entry, originalUrl, headers, generation) {
    const filters = currentFilters();
    const startMs = filters.quickStartMs === null ? hourStartMs(filters.startHour) : filters.quickStartMs;
    let fetchedRows = 0;

    const ensureCurrent = () => {
      if (generation !== filterGeneration) {
        throw staleFilterError();
      }
    };

    const processPage = (sourcePageNo, json) => {
      ensureCurrent();
      const data = json && json.data ? json.data : {};
      const lists = Array.isArray(data.lists) ? data.lists : [];

      if (!entry.template) {
        entry.sourceCount = Number(data.count || 0);
        entry.sourcePages = entry.sourceCount ? Math.ceil(entry.sourceCount / FETCH_PAGE_SIZE) : 0;
        entry.template = Object.assign({}, json, {
          data: Object.assign({}, data, { lists: [] })
        });
      }

      fetchedRows += lists.length;

      lists.forEach((row) => {
        if (rowMatches(row, filters)) {
          entry.filteredRows.push(row);
          entry.totalAmount += priceOf(row);
        }
      });

      ensureCurrent();
      const totalPagesText = entry.sourcePages ? String(entry.sourcePages) : '?';
      setStatus(
        `\u626b\u63cf ${sourcePageNo}/${totalPagesText}\uff0c` +
        `\u5df2\u7b5b\u51fa ${entry.filteredRows.length} \u5355 / ${moneyText(entry.totalAmount)}`
      );

      if (!lists.length) {
        return true;
      }
      if (entry.sourceCount && fetchedRows >= entry.sourceCount) {
        return true;
      }
      if (lists.length < FETCH_PAGE_SIZE) {
        return true;
      }

      if (startMs !== null) {
        const lastCreatedAt = parseDateTime(lists[lists.length - 1].create_time);
        if (lastCreatedAt !== null && lastCreatedAt < startMs) {
          return true;
        }
      }
      return false;
    };

    ensureCurrent();
    const firstPage = await fetchJson(sourceUrl(originalUrl, 1), headers, generation);
    let shouldStop = processPage(1, firstPage.json);

    for (let firstPageNo = 2; !shouldStop && firstPageNo <= MAX_SOURCE_PAGES;) {
      const lastKnownPage = entry.sourcePages || MAX_SOURCE_PAGES;
      const lastPageNo = Math.min(
        firstPageNo + SOURCE_FETCH_CONCURRENCY - 1,
        lastKnownPage,
        MAX_SOURCE_PAGES
      );
      const pageNumbers = Array.from(
        { length: lastPageNo - firstPageNo + 1 },
        (_, index) => firstPageNo + index
      );
      const pages = await Promise.all(pageNumbers.map(async (sourcePageNo) => {
        ensureCurrent();
        const { json } = await fetchJson(sourceUrl(originalUrl, sourcePageNo), headers, generation);
        return { sourcePageNo, json };
      }));

      for (const page of pages) {
        if (processPage(page.sourcePageNo, page.json)) {
          shouldStop = true;
          break;
        }
      }
      firstPageNo = lastPageNo + 1;
    }

    ensureCurrent();
    if (!entry.template) {
      entry.template = {
        code: 1,
        show: 0,
        msg: '',
        data: {
          count: 0,
          lists: [],
          page_no: 1,
          page_size: 15
        }
      };
    }

    ensureCurrent();
    setStatus(`\u5171 ${entry.filteredRows.length} \u5355 / ${moneyText(entry.totalAmount)}`);
    return entry;
  }

  async function fetchAddressListPage(originalUrl, pageNo, headers) {
    const { json } = await fetchJson(sourceUrl(originalUrl, pageNo), headers);
    if (!json || json.code !== 1 || !json.data) {
      throw new Error((json && json.msg) || '\u5df2\u53d1\u8d27\u8ba2\u5355\u5217\u8868\u8bfb\u53d6\u5931\u8d25');
    }
    return json.data;
  }

  function addressTrackingMatches(row, trackingNumber) {
    const target = normalizeText(trackingNumber);
    if (!target || !row) {
      return false;
    }
    return [
      row.out_delive_no,
      row.out_delivery_no,
      row.delive_no,
      row.delivery_no,
      row.express_no,
      row.logistics_no,
      row.tracking_no,
      row.waybill_no,
      row.deliveryInfo && row.deliveryInfo.out_delive_no,
      row.deliveryInfo && row.deliveryInfo.delivery_no,
      row.delivery_info && row.delivery_info.out_delive_no,
      row.delivery_info && row.delivery_info.delivery_no,
      row.logisticsInfo && row.logisticsInfo.out_delive_no,
      row.logisticsInfo && row.logisticsInfo.delivery_no,
      row.expressInfo && row.expressInfo.express_no
    ].some((value) => String(value || '')
      .split(/[\s,，;；|、]+/)
      .some((item) => normalizeText(item) === target));
  }

  async function findAddressStartOrder(trackingNumber, update) {
    const target = normalizeText(trackingNumber);
    const report = typeof update === 'function' ? update : () => {};
    const headers = withAuthHeaders(new Headers());
    const quickEndMs = Date.now();
    const quickStartMs = quickEndMs - QUICK_SHIPPED_WINDOW_MS;
    const scan = async (shippedFilter) => {
      const originalUrl = addressShippedFilterUrl(shippedFilter, target);
      let sourcePages = 0;
      let found = null;
      const processPage = async (pageNo, data) => {
        const orders = Array.isArray(data.lists) ? data.lists : [];
        if (!sourcePages) {
          const sourceCount = Number(data.count || 0);
          sourcePages = sourceCount ? Math.ceil(sourceCount / FETCH_PAGE_SIZE) : 0;
        }
        const recentOrders = orders.filter((row) => {
          const createdAt = parseDateTime(row && row.create_time);
          return createdAt !== null && createdAt >= quickStartMs && createdAt <= quickEndMs;
        });
        found = recentOrders.find((row) => addressTrackingMatches(row, target)) || found;
        if (!found) {
          // The shipped-list endpoint omits logistics fields; inspect only recent rows that need a detail lookup.
          const detailOrders = recentOrders.filter((row) => row && (row.id || row.order_id || row.orderId));
          let nextIndex = 0;
          const worker = async () => {
            while (!found && nextIndex < detailOrders.length) {
              const order = detailOrders[nextIndex++];
              try {
                const detail = await fetchOrderDetail(order.id || order.order_id || order.orderId, headers);
                if (addressTrackingMatches(detail, target)) {
                  found = Object.assign({}, order, detail);
                }
              } catch (error) {
                // A single detail failure must not prevent the remaining recent orders from being checked.
              }
            }
          };
          await Promise.all(
            Array.from({ length: Math.min(ADDRESS_DETAIL_CONCURRENCY, detailOrders.length) }, worker)
          );
        }
        const oldest = parseDateTime(orders[orders.length - 1] && orders[orders.length - 1].create_time);
        report(`\u8fd1\u4e24\u5929\u67e5\u627e\u7269\u6d41\u53f7 ${pageNo}/${sourcePages || '?'}...`);
        return Boolean(found) || !orders.length || orders.length < FETCH_PAGE_SIZE || (sourcePages && pageNo >= sourcePages) || (oldest !== null && oldest < quickStartMs);
      };

      const firstPage = await fetchAddressListPage(originalUrl, 1, headers);
      let shouldStop = await processPage(1, firstPage);
      for (let firstPageNo = 2; !shouldStop && firstPageNo <= MAX_SOURCE_PAGES;) {
        const lastPageNo = Math.min(
          firstPageNo + SOURCE_FETCH_CONCURRENCY - 1,
          sourcePages || MAX_SOURCE_PAGES,
          MAX_SOURCE_PAGES
        );
        const pageNumbers = Array.from(
          { length: lastPageNo - firstPageNo + 1 },
          (_, index) => firstPageNo + index
        );
        const pages = await Promise.all(
          pageNumbers.map(async (pageNo) => ({
            pageNo,
            data: await fetchAddressListPage(originalUrl, pageNo, headers)
          }))
        );
        for (const page of pages) {
          if (await processPage(page.pageNo, page.data)) {
            shouldStop = true;
            break;
          }
        }
        firstPageNo = lastPageNo + 1;
      }
      return found;
    };

    for (const shippedFilter of ADDRESS_SHIPPED_FILTERS) {
      const found = await scan(shippedFilter);
      if (found) {
        found.__codexAddressShippedFilter = shippedFilter;
        return found;
      }
    }
    return null;
  }

  async function collectAddressCandidates(
    startMs,
    endMs,
    update,
    shippedFilter = ADDRESS_SHIPPED_FILTERS[0],
    options
  ) {
    const originalUrl = addressShippedFilterUrl(shippedFilter);
    const headers = withAuthHeaders(new Headers());
    const candidates = [];
    let sourcePages = 0;

    const processPage = (pageNo, data) => {
      const orders = Array.isArray(data.lists) ? data.lists : [];
      if (!sourcePages) {
        const sourceCount = Number(data.count || 0);
        sourcePages = sourceCount ? Math.ceil(sourceCount / FETCH_PAGE_SIZE) : 0;
      }
      orders.forEach((order) => {
        if (addressListMatch(order, startMs, endMs, options)) {
          candidates.push(order);
        }
      });
      update(`\u626b\u63cf\u5df2\u53d1\u8d27 ${pageNo}/${sourcePages || '?'}\uff0c\u521d\u7b5b ${candidates.length} \u5355...`);
      if (!orders.length || orders.length < FETCH_PAGE_SIZE || (sourcePages && pageNo >= sourcePages)) {
        return true;
      }
      const oldest = parseDateTime(orders[orders.length - 1].create_time);
      return oldest !== null && oldest < startMs;
    };

    const firstPage = await fetchAddressListPage(originalUrl, 1, headers);
    let shouldStop = processPage(1, firstPage);
    for (let firstPageNo = 2; !shouldStop && firstPageNo <= MAX_SOURCE_PAGES;) {
      const lastPageNo = Math.min(
        firstPageNo + SOURCE_FETCH_CONCURRENCY - 1,
        sourcePages || MAX_SOURCE_PAGES,
        MAX_SOURCE_PAGES
      );
      const pageNumbers = Array.from(
        { length: lastPageNo - firstPageNo + 1 },
        (_, index) => firstPageNo + index
      );
      const pages = await Promise.all(
        pageNumbers.map(async (pageNo) => ({
          pageNo,
          data: await fetchAddressListPage(originalUrl, pageNo, headers)
        }))
      );
      for (const page of pages) {
        if (processPage(page.pageNo, page.data)) {
          shouldStop = true;
          break;
        }
      }
      firstPageNo = lastPageNo + 1;
    }
    const receivedData = await fetchAddressListPage(
      addressShippedFilterUrl(ADDRESS_RECEIVED_FILTER),
      1,
      headers
    );
    const receivedOrders = Array.isArray(receivedData.lists) ? receivedData.lists : [];
    receivedOrders.forEach((order) => {
      if (receivedAddressListMatch(order, startMs, endMs, options)) {
        candidates.push(order);
      }
    });
    update(`\u626b\u63cf\u5df2\u6536\u8d27\u9996\u9875\uff0c\u521d\u7b5b ${candidates.length} \u5355...`);
    const uniqueCandidates = Array.from(
      new Map(candidates.map((order) => [String(order.id || order.order_id || order.orderId), order])).values()
    );
    return uniqueCandidates.sort(compareAddressOrders);
  }

  async function fetchAddressDetail(id, headers) {
    try {
      return await fetchOrderDetail(id, headers);
    } catch (error) {
      return fetchOrderDetail(id, headers);
    }
  }

  async function collectAddressRows(candidates, update, options) {
    const headers = withAuthHeaders(new Headers());
    const rows = new Array(candidates.length);
    let nextIndex = 0;
    let completed = 0;
    let failed = 0;

    async function worker() {
      while (nextIndex < candidates.length) {
        const index = nextIndex;
        nextIndex += 1;
        try {
          const detail = await fetchAddressDetail(candidates[index].id, headers);
          const address = detail.addressInfo || {};
          const category = addressOrderCategory(detail);
          if (
            isAddressExportOrder(detail) &&
            addressCategoryEnabled(category, options) &&
            (category === 'plain' || validAddressTracking(detail.out_delive_no)) &&
            address.re_name &&
            address.re_detail
          ) {
            rows[index] = {
              category,
              createTime: addressOrderTime(detail) || addressOrderTime(candidates[index]),
              orderId: detail.id || candidates[index].id,
              values: [
                String(address.re_detail).trim(),
                String(address.re_name).trim(),
                ADDRESS_EXPORT_SENDER_ADDRESS,
                ADDRESS_EXPORT_SENDER_NAME_PHONE,
                category === 'plain' ? '' : String(detail.out_delive_no).trim()
              ]
            };
          }
        } catch (error) {
          failed += 1;
          console.warn(
            '[Guangdong address export] detail skipped:',
            candidates[index].id,
            error && error.message || error
          );
        }
        completed += 1;
        update(`\u8bfb\u53d6\u8ba2\u5355\u8be6\u60c5 ${completed}/${candidates.length}...`);
      }
    }

    await Promise.all(
      Array.from({ length: Math.min(ADDRESS_DETAIL_CONCURRENCY, candidates.length) }, worker)
    );
    const items = rows.filter(Boolean).sort(compareAddressItems);
    return { rows: items.map((item) => item.values), items, failed };
  }

  function setAddressDialogStatus(dialog, text) {
    const status = dialog && dialog.querySelector('[data-role="status"]');
    if (status) {
      status.textContent = text;
    }
    setStatus(text);
  }

  function readAddressDialogOptions(dialog) {
    return normalizeAddressExportOptions({
      includePostcard: dialog.querySelector('[data-role="include-postcard"]')?.checked
    });
  }

  function applyAddressDialogOptions(dialog, options) {
    const normalized = normalizeAddressExportOptions(options);
    const registered = dialog.querySelector('[data-role="include-registered"]');
    const postcard = dialog.querySelector('[data-role="include-postcard"]');
    if (registered) {
      registered.checked = true;
      registered.disabled = true;
    }
    if (postcard) {
      postcard.checked = normalized.includePostcard;
    }
  }

  function setAddressDialogOptionsDisabled(dialog, disabled) {
    ['include-registered', 'include-postcard'].forEach((role) => {
      const input = dialog.querySelector(`[data-role="${role}"]`);
      if (input) {
        input.disabled = role === 'include-registered' || disabled;
      }
    });
  }

  function resetAddressPreviewAfterOptionChange(dialog) {
    dialog.__codexAddressExport = null;
    const exportButton = dialog.querySelector('[data-action="export"]');
    const postalExportButton = dialog.querySelector('[data-action="export-postal"]');
    if (exportButton) {
      exportButton.disabled = true;
      exportButton.textContent = '确定导出';
    }
    if (postalExportButton) {
      postalExportButton.disabled = true;
      postalExportButton.textContent = '邮政地址导出';
    }
    renderAddressPreview(dialog, []);
    setAddressDialogStatus(dialog, '导出选项已修改，请重新扫描');
  }

  function renderAddressPreview(dialog, items) {
    const body = dialog.querySelector('[data-role="rows"]');
    if (!body) {
      return;
    }
    body.innerHTML = '';
    items.forEach((item) => {
      const tr = document.createElement('tr');
      const category = Array.isArray(item) ? 'registered' : item.category;
      if (category === 'postcard') {
        tr.className = 'codex-address-row-postcard';
      } else if (category === 'plain') {
        tr.className = 'codex-address-row-plain';
      }
      const values = Array.isArray(item) ? item : item.values;
      values.forEach((value, index) => {
        const td = document.createElement('td');
        const text = String(value || '');
        const highlightRange = index === 4 && addressTrackingHighlightRange(text);
        if (!highlightRange) {
          td.textContent = text;
        } else {
          const [start, end] = highlightRange;
          const highlight = document.createElement('strong');
          highlight.className = 'codex-address-tracking-check';
          highlight.textContent = text.slice(start, end);
          td.append(
            document.createTextNode(text.slice(0, start)),
            highlight,
            document.createTextNode(text.slice(end))
          );
        }
        tr.appendChild(td);
      });
      body.appendChild(tr);
    });
  }

  function resetAddressExportDialog(dialog) {
    const input = dialog.querySelector('[data-role="tracking"]');
    const exportButton = dialog.querySelector('[data-action="export"]');
    const postalExportButton = dialog.querySelector('[data-action="export-postal"]');
    if (input) {
      input.value = '';
    }
    if (exportButton) {
      exportButton.disabled = true;
      exportButton.textContent = '确定导出';
    }
    if (postalExportButton) {
      postalExportButton.disabled = true;
      postalExportButton.textContent = '邮政地址导出';
    }
    applyAddressDialogOptions(dialog, loadAddressExportOptions());
    setAddressDialogOptionsDisabled(dialog, false);
    dialog.__codexAddressExport = null;
    renderAddressPreview(dialog, []);
    setAddressDialogStatus(dialog, '\u8bf7\u8f93\u5165\u7b2c\u4e00\u5c01\u90ae\u4ef6\u7684\u7269\u6d41\u53f7');
  }

  async function runAddressExport(dialog) {
    if (addressExportRunning) {
      return;
    }
    const trackingInput = dialog.querySelector('[data-role="tracking"]');
    const scanButton = dialog.querySelector('[data-action="scan"]');
    const exportButton = dialog.querySelector('[data-action="export"]');
    const postalExportButton = dialog.querySelector('[data-action="export-postal"]');
    const options = saveAddressExportOptions(readAddressDialogOptions(dialog));
    const trackingNumber = normalizeText(trackingInput && trackingInput.value);
    if (!validAddressTracking(trackingNumber)) {
      setAddressDialogStatus(dialog, '\u8bf7\u8f93\u5165\u6709\u6548\u7684\u6302\u53f7\u4fe1\u7269\u6d41\u53f7');
      trackingInput && trackingInput.focus();
      return;
    }
    addressExportRunning = true;
    dialog.__codexAddressExport = null;
    renderAddressPreview(dialog, []);
    if (scanButton) {
      scanButton.disabled = true;
    }
    if (exportButton) {
      exportButton.disabled = true;
      exportButton.textContent = '确定导出';
    }
    if (postalExportButton) {
      postalExportButton.disabled = true;
      postalExportButton.textContent = '邮政地址导出';
    }
    setAddressDialogOptionsDisabled(dialog, true);
    try {
      setAddressDialogStatus(dialog, '\u6b63\u5728\u67e5\u627e\u9996\u5c01\u90ae\u4ef6...');
      const startOrder = await findAddressStartOrder(trackingNumber, (text) => setAddressDialogStatus(dialog, text));
      if (!startOrder) {
        throw new Error('\u672a\u627e\u5230\u8be5\u7269\u6d41\u53f7\u5bf9\u5e94\u7684\u5df2\u53d1\u8d27\u8ba2\u5355');
      }
      const startMs = parseDateTime(startOrder.create_time);
      if (startMs === null) {
        throw new Error('\u7269\u6d41\u53f7\u8ba2\u5355\u7f3a\u5c11\u4e0b\u5355\u65f6\u95f4');
      }
      const endMs = Date.now();
      const candidates = await collectAddressCandidates(
        startMs,
        endMs,
        (text) => setAddressDialogStatus(dialog, text),
        startOrder.__codexAddressShippedFilter || ADDRESS_SHIPPED_FILTERS[0],
        options
      );
      const result = await collectAddressRows(
        candidates,
        (text) => setAddressDialogStatus(dialog, text),
        options
      );
      const start = new Date(startMs);
      const end = new Date(endMs);
      dialog.__codexAddressExport = {
        rows: result.rows,
        items: result.items,
        start,
        end,
        failed: result.failed,
        trackingNumber,
        options
      };
      renderAddressPreview(dialog, result.items);
      if (!result.rows.length) {
        setAddressDialogStatus(dialog, '\u6ca1\u6709\u627e\u5230\u7b26\u5408\u6761\u4ef6\u7684\u8ba2\u5355');
        return;
      }
      if (exportButton) {
        exportButton.disabled = false;
      }
      if (postalExportButton) {
        postalExportButton.disabled = false;
      }
      if (result.failed) {
        setAddressDialogStatus(dialog, `${addressSummaryText(result.items)}，${result.failed} 单详情读取失败，请核对后导出`);
      } else {
        setAddressDialogStatus(dialog, `${addressSummaryText(result.items)}，请核对后点击“确定导出”或“邮政地址导出”`);
      }
    } catch (error) {
      console.error('[Guangdong address export] failed:', error);
      setAddressDialogStatus(dialog, error && error.message || String(error));
    } finally {
      addressExportRunning = false;
      if (scanButton) {
        scanButton.disabled = false;
      }
      setAddressDialogOptionsDisabled(dialog, false);
    }
  }

  function confirmAddressExport(dialog) {
    const state = dialog.__codexAddressExport;
    if (!state || !state.rows || !state.rows.length) {
      setAddressDialogStatus(dialog, '\u8bf7\u5148\u626b\u63cf\u5e76\u6838\u5bf9\u8ba2\u5355');
      return;
    }
    const exportButton = dialog.querySelector('[data-action="export"]');
    if (exportButton) {
      exportButton.disabled = true;
    }
    try {
      writeAddressExcel(state.rows);
      if (exportButton) {
        exportButton.textContent = '导出成功';
      }
      setAddressDialogStatus(
        dialog,
        `\u5df2\u5bfc\u51fa ${state.rows.length} \u6761${state.failed ? `\uff0c${state.failed} \u5355\u8be6\u60c5\u8bfb\u53d6\u5931\u8d25` : ''}`
      );
    } catch (error) {
      console.error('[Guangdong address export] failed:', error);
      setAddressDialogStatus(dialog, `\u5bfc\u51fa\u5931\u8d25\uff1a${error && error.message || error}`);
      if (exportButton) {
        exportButton.disabled = false;
        exportButton.textContent = '确定导出';
      }
    }
  }

  function confirmPostalAddressExport(dialog) {
    const state = dialog.__codexAddressExport;
    if (!state || !state.rows || !state.rows.length) {
      setAddressDialogStatus(dialog, '\u8bf7\u5148\u626b\u63cf\u5e76\u6838\u5bf9\u8ba2\u5355');
      return;
    }
    const postalExportButton = dialog.querySelector('[data-action="export-postal"]');
    if (postalExportButton) {
      postalExportButton.disabled = true;
    }
    try {
      writePostalAddressExcel(state.rows);
      if (postalExportButton) {
        postalExportButton.textContent = '邮政导出成功';
      }
      setAddressDialogStatus(
        dialog,
        `\u5df2\u5bfc\u51fa\u90ae\u653f\u5730\u5740 ${state.rows.length} \u6761${state.failed ? `\uff0c${state.failed} \u5355\u8be6\u60c5\u8bfb\u53d6\u5931\u8d25` : ''}`
      );
    } catch (error) {
      console.error('[Guangdong postal address export] failed:', error);
      setAddressDialogStatus(dialog, `\u90ae\u653f\u5730\u5740\u5bfc\u51fa\u5931\u8d25\uff1a${error && error.message || error}`);
      if (postalExportButton) {
        postalExportButton.disabled = false;
        postalExportButton.textContent = '邮政地址导出';
      }
    }
  }

  function addressExportDialogStyle() {
    return `
      #${ADDRESS_EXPORT_DIALOG_ID} {
        position: fixed;
        top: 50%;
        left: 50%;
        transform: translate(-50%, -50%);
        margin: 0;
        width: min(1120px, calc(100vw - 32px));
        max-width: calc(100vw - 32px);
        max-height: calc(100vh - 32px);
        overflow: auto;
        border: 0;
        border-radius: 8px;
        padding: 0;
        color: #111827;
      }
      #${ADDRESS_EXPORT_DIALOG_ID}::backdrop {
        background: rgba(15, 23, 42, .38);
      }
      #${ADDRESS_EXPORT_DIALOG_ID} form {
        margin: 0;
        padding: 18px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} h2 {
        margin: 0 0 14px;
        font-size: 18px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-input {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-bottom: 12px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} label {
        white-space: nowrap;
        font-size: 13px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-options {
        display: flex;
        align-items: center;
        flex-wrap: wrap;
        gap: 12px;
        margin-bottom: 12px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-options label {
        display: inline-flex;
        align-items: center;
        gap: 4px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-options input {
        width: auto;
        height: auto;
        margin: 0;
        padding: 0;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} input {
        width: 260px;
        height: 32px;
        border: 1px solid #d1d5db;
        border-radius: 6px;
        padding: 0 10px;
        box-sizing: border-box;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-preview {
        max-height: 58vh;
        overflow: auto;
        border: 1px solid #e5e7eb;
        border-radius: 6px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} table {
        width: 100%;
        min-width: 920px;
        border-collapse: collapse;
        font-size: 13px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} th,
      #${ADDRESS_EXPORT_DIALOG_ID} td {
        padding: 8px 10px;
        border-bottom: 1px solid #f0f1f3;
        text-align: left;
        white-space: pre-wrap;
        vertical-align: top;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} th {
        position: sticky;
        top: 0;
        background: #f3f4f6;
        z-index: 1;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} tr.codex-address-row-postcard {
        background: #fff7ed;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} tr.codex-address-row-plain {
        background: #eff6ff;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-tracking-check {
        color: #dc2626;
        font-weight: 700;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-actions {
        display: flex;
        align-items: center;
        gap: 10px;
        margin-top: 14px;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} button {
        height: 34px;
        border: 1px solid #d1d5db;
        border-radius: 6px;
        background: #fff;
        padding: 0 12px;
        cursor: pointer;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} [data-action="scan"],
      #${ADDRESS_EXPORT_DIALOG_ID} [data-action="export"] {
        border-color: #16a34a;
        background: #16a34a;
        color: #fff;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} [data-action="export-postal"] {
        border-color: #00775f;
        background: #00775f;
        color: #fff;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} button:disabled {
        cursor: not-allowed;
        opacity: .58;
      }
      #${ADDRESS_EXPORT_DIALOG_ID} [data-role="status"] {
        margin-left: auto;
        color: #2563eb;
        font-size: 13px;
      }
      @media (max-width: 640px) {
        #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-input {
          align-items: stretch;
          flex-direction: column;
        }
        #${ADDRESS_EXPORT_DIALOG_ID} input {
          width: 100%;
        }
        #${ADDRESS_EXPORT_DIALOG_ID} .codex-address-actions {
          align-items: stretch;
          flex-direction: column;
        }
        #${ADDRESS_EXPORT_DIALOG_ID} [data-role="status"] {
          margin-left: 0;
        }
      }
    `;
  }

  function addressExportDialogHtml() {
    return `
      <form method="dialog">
        <h2>导出广东已发货地址</h2>
        <div class="codex-address-input">
          <label for="${ADDRESS_EXPORT_DIALOG_ID}-tracking">第一封邮件物流号</label>
          <input id="${ADDRESS_EXPORT_DIALOG_ID}-tracking" data-role="tracking" type="text" autocomplete="off" placeholder="请输入挂号信物流号">
        </div>
        <div class="codex-address-options" aria-label="导出订单类型">
          <label><input type="checkbox" data-role="include-registered" checked disabled>挂号信</label>
          <label><input type="checkbox" data-role="include-postcard">明信片</label>
        </div>
        <div class="codex-address-preview">
          <table>
            <thead><tr><th>收件人地址</th><th>收件人姓名</th><th>寄件人地址</th><th>寄件人姓名电话</th><th>挂号信邮件号码</th></tr></thead>
            <tbody data-role="rows"></tbody>
          </table>
        </div>
        <div class="codex-address-actions">
          <button type="button" data-action="scan">确定并扫描</button>
          <button type="button" data-action="export" disabled>确定导出</button>
          <button type="button" data-action="export-postal" disabled>邮政地址导出</button>
          <button type="button" data-action="close">关闭</button>
          <span data-role="status">请输入第一封邮件的物流号</span>
        </div>
      </form>
    `;
  }

  function closeAddressExportDialog(dialog) {
    if (typeof dialog.close === 'function') {
      dialog.close();
    } else {
      dialog.removeAttribute('open');
    }
  }

  function ensureAddressExportDialog() {
    const existing = document.getElementById(ADDRESS_EXPORT_DIALOG_ID);
    if (existing) {
      return existing;
    }
    if (!document.body) {
      return null;
    }
    const style = document.createElement('style');
    style.id = ADDRESS_EXPORT_STYLE_ID;
    style.textContent = addressExportDialogStyle();
    (document.head || document.body).appendChild(style);

    const dialog = document.createElement('dialog');
    dialog.id = ADDRESS_EXPORT_DIALOG_ID;
    dialog.innerHTML = addressExportDialogHtml();
    document.body.appendChild(dialog);
    dialog.querySelector('[data-action="scan"]').addEventListener('click', () => runAddressExport(dialog));
    dialog.querySelector('[data-action="export"]').addEventListener('click', () => confirmAddressExport(dialog));
    dialog.querySelector('[data-action="export-postal"]').addEventListener('click', () => confirmPostalAddressExport(dialog));
    dialog.querySelector('[data-action="close"]').addEventListener('click', () => closeAddressExportDialog(dialog));
    ['include-postcard'].forEach((role) => {
      dialog.querySelector(`[data-role="${role}"]`)?.addEventListener('change', () => {
        const options = saveAddressExportOptions(readAddressDialogOptions(dialog));
        applyAddressDialogOptions(dialog, options);
        resetAddressPreviewAfterOptionChange(dialog);
      });
    });
    return dialog;
  }

  function openAddressExportDialog() {
    const dialog = ensureAddressExportDialog();
    if (!dialog) {
      return;
    }
    resetAddressExportDialog(dialog);
    if (typeof dialog.showModal === 'function') {
      dialog.showModal();
    } else {
      dialog.setAttribute('open', '');
    }
  }

  function createAddressExportButton() {
    const existing = document.getElementById(ADDRESS_EXPORT_BUTTON_ID);
    if (existing) {
      return existing;
    }
    const button = document.createElement('button');
    button.id = ADDRESS_EXPORT_BUTTON_ID;
    button.type = 'button';
    button.className = 'codex-export-button';
    button.textContent = '\u5bfc\u51fa\u5e7f\u4e1c\u5df2\u53d1\u8d27\u5730\u5740';
    button.title = '\u6309\u7b2c\u4e00\u5c01\u90ae\u4ef6\u7269\u6d41\u53f7\u626b\u63cf\u5e76\u6838\u5bf9\u540e\u5bfc\u51fa';
    button.addEventListener('click', openAddressExportDialog);
    return button;
  }

  async function filteredPayload(originalUrl, headers, generation) {
    const key = cacheKey(originalUrl);
    const entry = freshEntry(key);

    if (!entry.promise) {
      activeScanGeneration = generation;
      entry.promise = collectFilteredRows(entry, originalUrl, headers, generation)
        .catch((error) => {
          cache.delete(key);
          throw error;
        })
        .finally(() => {
          if (activeScanGeneration === generation) {
            activeScanGeneration = null;
          }
        });
    }

    await entry.promise;
    if (generation !== filterGeneration) {
      throw staleFilterError();
    }

    const { pageNo, pageSize } = pageParams(originalUrl);
    const templateData = entry.template.data || {};
    const result = Object.assign({}, entry.template, {
      data: Object.assign({}, templateData, {
        count: entry.filteredRows.length,
        lists: pageSlice(entry.filteredRows, pageNo, pageSize),
        page_no: pageNo,
        page_size: pageSize
      })
    });

    if (generation !== filterGeneration) {
      throw staleFilterError();
    }
    setStatus(`\u5171 ${entry.filteredRows.length} \u5355 / ${moneyText(entry.totalAmount)}`);
    return result;
  }

  async function filteredRowsForCurrentRequest() {
    if (!latestListRequest) {
      const currentUrl = `/order/lists?page_no=1&page_size=15&order_no=&order_type=&transaction_id=&out_delive_no=&order_status=&pay_status=&pay_type=&user_id=&message=&is_delete=&create_time=&status_name=&remark=`;
      latestListRequest = { url: currentUrl, headers: new Headers() };
    }

    const key = cacheKey(latestListRequest.url);
    const entry = freshEntry(key);
    if (!entry.promise) {
      entry.promise = collectFilteredRows(entry, latestListRequest.url, latestListRequest.headers, filterGeneration).catch((error) => {
        cache.delete(key);
        throw error;
      });
    }
    await entry.promise;
    return {
      rows: entry.filteredRows.slice(),
      headers: withAuthHeaders(latestListRequest.headers)
    };
  }

  async function exportPreparedPhotos() {
    if (exportRunning) {
      return;
    }
    exportRunning = true;
    if (exportButton) {
      exportButton.disabled = true;
    }

    try {
      updateExportStatus('\u6b63\u5728\u626b\u63cf\u7b5b\u9009\u8ba2\u5355...');

      const { rows, headers } = await filteredRowsForCurrentRequest();
      const preparedRows = rows
        .filter(isPreparedOrder)
        .sort((left, right) => {
          const leftTime = parseDateTime(left.create_time) || 0;
          const rightTime = parseDateTime(right.create_time) || 0;
          if (leftTime !== rightTime) {
            return leftTime - rightTime;
          }
          return Number(left.id || 0) - Number(right.id || 0);
        });

      if (!preparedRows.length) {
        updateExportStatus('\u5f53\u524d\u7b5b\u9009\u4e0b\u6ca1\u6709\u51c6\u5907\u4e2d\u8ba2\u5355');
        return;
      }

      const downloads = [];
      for (let index = 0; index < preparedRows.length; index += 1) {
        const row = preparedRows[index];
        updateExportStatus(`\u8bfb\u53d6\u8be6\u60c5 ${index + 1}/${preparedRows.length}`);
        const detail = await fetchOrderDetail(row.id, headers);
        if (!isPreparedOrder(detail)) {
          continue;
        }
        const photos = imageUrlsFromDetail(detail);
        detail.row_create_time = row.create_time;
        photos.forEach((photoUrl, photoIndex) => {
          const baseFileName = photoFileName(detail, photoIndex, photoUrl);
          downloads.push({
            orderId: detail.id || row.id,
            createTime: detail.create_time || row.create_time,
            url: photoUrl,
            fileName: baseFileName
          });
        });
      }

      if (!downloads.length) {
        updateExportStatus(`\u5df2\u68c0\u67e5 ${preparedRows.length} \u5355\uff0c\u672a\u627e\u5230\u9700\u5bfc\u51fa\u7684\u7167\u7247`);
        return;
      }

      for (let index = 0; index < downloads.length; index += 1) {
        const item = downloads[index];
        updateExportStatus(`\u4e0b\u8f7d\u7167\u7247 ${index + 1}/${downloads.length}`);
        await triggerBareDownload(item.url, item.fileName);
        await delay(120);
      }

      updateExportStatus(`\u5df2\u53d1\u8d77 ${downloads.length} \u5f20\u7167\u7247\u4e0b\u8f7d`);
    } catch (error) {
      console.error('[Order photo export] failed:', error);
      updateExportStatus(`\u5bfc\u51fa\u5931\u8d25\uff1a${error.message || error}`);
    } finally {
      exportRunning = false;
      if (exportButton) {
        exportButton.disabled = false;
        window.setTimeout(() => {
          if (!exportRunning && exportButton) {
            exportButton.textContent = '\u5bfc\u51fa\u51c6\u5907\u4e2d\u7167\u7247';
          }
        }, 2500);
      }
    }
  }

  function isOrderDetailPage() {
    return /\/admin123\/finance\/order\/detail(?:$|[/?#])/.test(window.location.href);
  }

  function currentOrderId() {
    try {
      const parsed = new URL(window.location.href);
      return parsed.searchParams.get('id') || parsed.searchParams.get('order_id') || '';
    } catch (error) {
      return '';
    }
  }


  function isSinglePhotoExported(orderId) {
    if (!orderId) return false;
    try {
      const stored = JSON.parse(sessionStorage.getItem(SINGLE_PHOTO_EXPORT_SESSION_KEY) || '{}');
      return Boolean(stored && stored[String(orderId)]);
    } catch (error) {
      return false;
    }
  }

  function markSinglePhotoExported(orderId) {
    if (!orderId) return;
    try {
      const stored = JSON.parse(sessionStorage.getItem(SINGLE_PHOTO_EXPORT_SESSION_KEY) || '{}');
      stored[String(orderId)] = true;
      sessionStorage.setItem(SINGLE_PHOTO_EXPORT_SESSION_KEY, JSON.stringify(stored));
    } catch (error) {
      // Session storage may be unavailable; the current button still shows completion.
    }
  }

  function updateSinglePhotoExportStatus(button, text) {
    if (button) {
      button.textContent = text;
    }
    setStatus(text);
  }

  async function exportCurrentOrderPhotos(button) {
    if (singlePhotoExportRunning) {
      return;
    }
    singlePhotoExportRunning = true;
    const originalText = button ? button.textContent : '\u5bfc\u51fa\u672c\u5355\u6240\u6709\u56fe\u7247';
    if (button) {
      button.disabled = true;
      button.classList.remove('codex-single-photo-export-complete');
    }

    try {
      const orderId = currentOrderId();
      if (!orderId) {
        updateSinglePhotoExportStatus(button, '\u672a\u627e\u5230\u5f53\u524d\u8ba2\u5355');
        return;
      }

      updateSinglePhotoExportStatus(button, '\u6b63\u5728\u8bfb\u53d6\u8ba2\u5355\u8be6\u60c5...');
      const detail = await fetchOrderDetail(orderId);
      const photos = imageUrlsFromDetail(detail);
      if (!photos.length) {
        updateSinglePhotoExportStatus(button, '\u672c\u5355\u672a\u627e\u5230\u53ef\u5bfc\u51fa\u7684\u56fe\u7247');
        return;
      }

      detail.row_create_time = detail.create_time;
      for (let index = 0; index < photos.length; index += 1) {
        updateSinglePhotoExportStatus(button, `\u4e0b\u8f7d\u7167\u7247 ${index + 1}/${photos.length}`);
        await triggerBareDownload(photos[index], photoFileName(detail, index, photos[index]));
        await delay(120);
      }
      updateSinglePhotoExportStatus(button, `\u5df2\u53d1\u8d77 ${photos.length} \u5f20\u7167\u7247\u4e0b\u8f7d`);
      if (button) {
        button.classList.add('codex-single-photo-export-complete');
      }
      markSinglePhotoExported(orderId);
    } catch (error) {
      console.error('[Order single photo export] failed:', error);
      updateSinglePhotoExportStatus(button, `\u5bfc\u51fa\u5931\u8d25\uff1a${error.message || error}`);
    } finally {
      singlePhotoExportRunning = false;
      if (button) {
        button.disabled = false;
        if (!button.classList.contains('codex-single-photo-export-complete')) {
          window.setTimeout(() => {
            if (!singlePhotoExportRunning && button.isConnected) {
              button.textContent = originalText;
            }
          }, 2500);
        }
      }
    }
  }

  function jsonResponse(payload) {
    return new Response(JSON.stringify(payload), {
      status: 200,
      statusText: 'OK',
      headers: {
        'Content-Type': 'application/json;charset=utf-8'
      }
    });
  }

  function installFetchFilter() {
    if (!nativeFetch || !window.Response) {
      return;
    }

    pageWindow.fetch = async function filteredFetch(input, init) {
      const url = inputUrl(input);
      if (isOrderListUrl(url)) {
        stopActiveScanBeforeNewListRequest();
        const requestGeneration = filterGeneration;
        try {
          const headers = mergeFetchHeaders(input, init);
          latestListRequest = { url, headers };
          const payload = await filteredPayload(url, headers, requestGeneration);
          if (requestGeneration !== filterGeneration) {
            throw staleFetchAbortError();
          }
          return jsonResponse(payload);
        } catch (error) {
          if (isStaleFilterError(error) || (error && error.name === 'AbortError')) {
            throw staleFetchAbortError();
          }
          console.warn('[Order province/hour filter] fetch fallback:', error);
          clearFilterCache();
          setStatus(`\u7b5b\u9009\u5931\u8d25\uff1a${error.message || error}`);
        }
      }
      return nativeFetch(input, init);
    };
  }

  function installXhrFilter() {
    if (!NativeXHR || !nativeFetch) {
      return;
    }

    function WrappedXMLHttpRequest() {
      this._xhr = new NativeXHR();
      this._headers = {};
      this._listeners = {};
      this._method = 'GET';
      this._url = '';
      this._async = true;
      this._user = undefined;
      this._password = undefined;
      this._fakeMode = false;
      this._fakeReadyState = 0;
      this._fakeStatus = 0;
      this._fakeStatusText = '';
      this._fakeResponseText = '';
      this._fakeResponse = '';
      this._fakeResponseURL = '';
      this._responseType = '';
      this._fakeAborted = false;
      this._filterGeneration = filterGeneration;
      this.onreadystatechange = null;
      this.onload = null;
      this.onloadend = null;
      this.onerror = null;
      this.onabort = null;
      this.ontimeout = null;

      ['readystatechange', 'load', 'loadend', 'error', 'abort', 'timeout', 'progress'].forEach((type) => {
        this._xhr.addEventListener(type, (event) => {
          if (!this._fakeMode) {
            this._emit(type, event);
          }
        });
      });
    }

    WrappedXMLHttpRequest.UNSENT = 0;
    WrappedXMLHttpRequest.OPENED = 1;
    WrappedXMLHttpRequest.HEADERS_RECEIVED = 2;
    WrappedXMLHttpRequest.LOADING = 3;
    WrappedXMLHttpRequest.DONE = 4;

    WrappedXMLHttpRequest.prototype.UNSENT = 0;
    WrappedXMLHttpRequest.prototype.OPENED = 1;
    WrappedXMLHttpRequest.prototype.HEADERS_RECEIVED = 2;
    WrappedXMLHttpRequest.prototype.LOADING = 3;
    WrappedXMLHttpRequest.prototype.DONE = 4;

    WrappedXMLHttpRequest.prototype._emit = function (type, originalEvent) {
      const event = originalEvent || { type, target: this, currentTarget: this };
      const handler = this[`on${type}`];
      if (typeof handler === 'function') {
        handler.call(this, event);
      }
      (this._listeners[type] || []).slice().forEach((listener) => {
        if (typeof listener === 'function') {
          listener.call(this, event);
        } else if (listener && typeof listener.handleEvent === 'function') {
          listener.handleEvent(event);
        }
      });
    };

    WrappedXMLHttpRequest.prototype._setFakeState = function (readyState) {
      this._fakeReadyState = readyState;
      this._emit('readystatechange');
    };

    WrappedXMLHttpRequest.prototype._finishStale = function () {
      if (this._fakeAborted) {
        return;
      }
      this._fakeAborted = true;
      this._fakeStatus = 0;
      this._setFakeState(4);
      this._emit('abort');
      this._emit('loadend');
    };

    WrappedXMLHttpRequest.prototype._sendNative = function (body) {
      this._fakeMode = false;
      this._xhr.open(this._method, this._url, this._async, this._user, this._password);
      this._xhr.responseType = this._responseType;
      this._xhr.withCredentials = this.withCredentials;
      this._xhr.timeout = this.timeout;
      Object.keys(this._headers).forEach((key) => {
        this._xhr.setRequestHeader(key, this._headers[key]);
      });
      this._xhr.send(body);
    };

    WrappedXMLHttpRequest.prototype.open = function (method, url, async, user, password) {
      this._method = method || 'GET';
      this._url = inputUrl(url);
      this._async = async !== false;
      this._user = user;
      this._password = password;
      this._fakeMode = isOrderListUrl(this._url);
      this._fakeAborted = false;
      this._filterGeneration = filterGeneration;

      if (this._fakeMode) {
        this._fakeResponseURL = parseUrl(this._url).href;
        this._setFakeState(1);
      } else {
        this._xhr.open(method, url, async, user, password);
      }
    };

    WrappedXMLHttpRequest.prototype.setRequestHeader = function (key, value) {
      this._headers[key] = value;
      if (!this._fakeMode) {
        this._xhr.setRequestHeader(key, value);
      }
    };

    WrappedXMLHttpRequest.prototype.send = function (body) {
      if (!this._fakeMode) {
        this._xhr.send(body);
        return;
      }

      const headers = xhrHeadersToHeaders(this._headers);
      latestListRequest = { url: this._url, headers };

      stopActiveScanBeforeNewListRequest();
      this._filterGeneration = filterGeneration;
      const requestGeneration = this._filterGeneration;
      filteredPayload(this._url, headers, requestGeneration)
        .then((payload) => {
          if (this._fakeAborted || requestGeneration !== filterGeneration) {
            this._finishStale();
            return;
          }
          const text = JSON.stringify(payload);
          this._fakeStatus = 200;
          this._fakeStatusText = 'OK';
          this._fakeResponseText = text;
          this._fakeResponse = this._responseType === 'json' ? payload : text;
          this._setFakeState(2);
          this._setFakeState(3);
          this._setFakeState(4);
          this._emit('load');
          this._emit('loadend');
        })
        .catch((error) => {
          if (this._fakeAborted) {
            return;
          }
          if (isStaleFilterError(error)) {
            this._finishStale();
            return;
          }
          console.warn('[Order province/hour filter] xhr fallback:', error);
          clearFilterCache();
          setStatus(`\u7b5b\u9009\u5931\u8d25\uff1a${error.message || error}`);
          this._sendNative(body);
        });
    };

    WrappedXMLHttpRequest.prototype.abort = function () {
      if (this._fakeMode) {
        this._finishStale();
      } else {
        this._xhr.abort();
      }
    };

    WrappedXMLHttpRequest.prototype.addEventListener = function (type, listener) {
      if (!this._listeners[type]) {
        this._listeners[type] = [];
      }
      this._listeners[type].push(listener);
    };

    WrappedXMLHttpRequest.prototype.removeEventListener = function (type, listener) {
      const listeners = this._listeners[type] || [];
      this._listeners[type] = listeners.filter((item) => item !== listener);
    };

    WrappedXMLHttpRequest.prototype.dispatchEvent = function (event) {
      this._emit(event.type, event);
      return true;
    };

    WrappedXMLHttpRequest.prototype.getAllResponseHeaders = function () {
      if (this._fakeMode) {
        return 'content-type: application/json;charset=utf-8\r\n';
      }
      return this._xhr.getAllResponseHeaders();
    };

    WrappedXMLHttpRequest.prototype.getResponseHeader = function (name) {
      if (this._fakeMode) {
        return normalizeText(name).toLowerCase() === 'content-type'
          ? 'application/json;charset=utf-8'
          : null;
      }
      return this._xhr.getResponseHeader(name);
    };

    WrappedXMLHttpRequest.prototype.overrideMimeType = function (mimeType) {
      if (!this._fakeMode && this._xhr.overrideMimeType) {
        this._xhr.overrideMimeType(mimeType);
      }
    };

    Object.defineProperties(WrappedXMLHttpRequest.prototype, {
      readyState: {
        get() {
          return this._fakeMode ? this._fakeReadyState : this._xhr.readyState;
        }
      },
      status: {
        get() {
          return this._fakeMode ? this._fakeStatus : this._xhr.status;
        }
      },
      statusText: {
        get() {
          return this._fakeMode ? this._fakeStatusText : this._xhr.statusText;
        }
      },
      responseText: {
        get() {
          return this._fakeMode ? this._fakeResponseText : this._xhr.responseText;
        }
      },
      response: {
        get() {
          return this._fakeMode ? this._fakeResponse : this._xhr.response;
        }
      },
      responseURL: {
        get() {
          return this._fakeMode ? this._fakeResponseURL : this._xhr.responseURL;
        }
      },
      responseType: {
        get() {
          return this._fakeMode ? this._responseType : this._xhr.responseType;
        },
        set(value) {
          this._responseType = value;
          if (!this._fakeMode) {
            this._xhr.responseType = value;
          }
        }
      },
      withCredentials: {
        get() {
          return this._xhr.withCredentials;
        },
        set(value) {
          this._xhr.withCredentials = value;
        }
      },
      timeout: {
        get() {
          return this._xhr.timeout;
        },
        set(value) {
          this._xhr.timeout = value;
        }
      },
      upload: {
        get() {
          return this._xhr.upload;
        }
      }
    });

    pageWindow.XMLHttpRequest = WrappedXMLHttpRequest;
  }

  function addStyle() {
    if (document.getElementById('codex-order-filter-style')) {
      return;
    }
    const style = document.createElement('style');
    style.id = 'codex-order-filter-style';
    style.textContent = `
      #codex-order-filter {
        display: inline-flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 12px;
        margin-right: 14px;
        vertical-align: middle;
      }
      #codex-order-filter .codex-field {
        display: inline-flex;
        align-items: center;
        gap: 8px;
        min-height: 32px;
      }
      #codex-order-filter label {
        color: #606266;
        font-size: 14px;
        white-space: nowrap;
      }
      #codex-order-filter select,
      #codex-order-filter input {
        height: 32px;
        border: 1px solid #dcdfe6;
        border-radius: 4px;
        background: #fff;
        color: #303133;
        font-size: 14px;
        outline: none;
        padding: 0 10px;
        box-sizing: border-box;
      }
      #codex-order-filter select {
        width: 130px;
      }
      #codex-order-filter input {
        width: 176px;
      }
      #codex-order-filter .codex-export-button {
        height: 32px;
        border: 0;
        border-radius: 4px;
        color: #fff;
        cursor: pointer;
        font-size: 13px;
        padding: 0 12px;
        white-space: nowrap;
      }
      #codex-order-filter .codex-export-button {
        background: #16a34a;
      }
      #codex-order-filter .codex-export-button:disabled {
        cursor: not-allowed;
        opacity: 0.68;
      }
      .codex-single-photo-export-button,
      .codex-single-photo-export-button:hover,
      .codex-single-photo-export-button:focus {
        background: #16a34a !important;
        border-color: #16a34a !important;
        color: #fff !important;
      }
      .codex-single-photo-export-button:disabled {
        cursor: not-allowed;
        opacity: 0.68;
      }
      .codex-single-photo-export-button.codex-single-photo-export-complete,
      .codex-single-photo-export-button.codex-single-photo-export-complete:hover,
      .codex-single-photo-export-button.codex-single-photo-export-complete:focus {
        background: #dc2626 !important;
        border-color: #dc2626 !important;
        color: #fff !important;
      }
      #codex-order-filter .codex-stat {
        min-width: 176px;
        height: 32px;
        display: inline-flex;
        align-items: center;
        padding: 0 10px;
        border: 1px solid #c6e2ff;
        border-radius: 4px;
        background: #ecf5ff;
        color: #1d4ed8;
        font-size: 13px;
        white-space: nowrap;
      }
      .codex-version-badge {
        display: inline-flex;
        align-items: center;
        height: 28px;
        margin-left: 8px;
        padding: 0 8px;
        border: 1px solid #dcdfe6;
        border-radius: 4px;
        background: #f5f7fa;
        color: #606266;
        font-size: 12px;
        line-height: 1;
        white-space: nowrap;
        vertical-align: middle;
      }
      @media (max-width: ${MOBILE_MAX_WIDTH}px) {
        html,
        body,
        #app {
          width: 100% !important;
          max-width: 100% !important;
          overflow-x: hidden !important;
          letter-spacing: 0 !important;
        }

        body.codex-mobile-admin,
        body.codex-mobile-admin * {
          box-sizing: border-box !important;
          letter-spacing: 0 !important;
        }

        body.codex-mobile-admin .p-4 {
          padding: 8px !important;
        }

        body.codex-mobile-admin .el-container,
        body.codex-mobile-admin .layout,
        body.codex-mobile-admin .layout-default,
        body.codex-mobile-admin .layout-container,
        body.codex-mobile-admin .app-wrapper,
        body.codex-mobile-admin .main-container,
        body.codex-mobile-admin .app-main,
        body.codex-mobile-admin .main-wrap,
        body.codex-mobile-admin main {
          width: 100% !important;
          max-width: 100% !important;
          min-width: 0 !important;
          margin-left: 0 !important;
        }

        body.codex-mobile-admin .header,
        body.codex-mobile-admin .app-header,
        body.codex-mobile-admin .navbar,
        body.codex-mobile-admin .layout-header,
        body.codex-mobile-admin header {
          min-width: 0 !important;
          max-width: 100% !important;
          overflow: hidden !important;
        }

        body.codex-mobile-admin .app-tabs,
        body.codex-mobile-admin .el-tabs__header,
        body.codex-mobile-admin .el-tabs__nav-wrap,
        body.codex-mobile-admin .el-tabs__nav-scroll {
          max-width: 100% !important;
          overflow-x: auto !important;
          overflow-y: hidden !important;
        }

        body.codex-mobile-admin .el-card,
        body.codex-mobile-admin .el-card__body,
        body.codex-mobile-admin .page,
        body.codex-mobile-admin .page-content,
        body.codex-mobile-admin .content,
        body.codex-mobile-admin .container {
          width: 100% !important;
          max-width: 100% !important;
          min-width: 0 !important;
        }

        body.codex-mobile-admin .el-card {
          overflow: visible !important;
        }

        body.codex-mobile-admin .el-card__body {
          padding: 10px !important;
        }

        body.codex-mobile-admin .flex {
          min-width: 0 !important;
        }

        body.codex-mobile-admin .el-row,
        body.codex-mobile-admin .flex:has(.el-col-12) {
          flex-wrap: wrap !important;
        }

        body.codex-mobile-admin .el-col-4,
        body.codex-mobile-admin .el-col-8,
        body.codex-mobile-admin .el-col-12,
        body.codex-mobile-admin .el-col-16,
        body.codex-mobile-admin [class*="el-col-12"] {
          flex: 0 0 100% !important;
          max-width: 100% !important;
          width: 100% !important;
        }

        body.codex-mobile-admin [class*="basis-"],
        body.codex-mobile-admin .basis-40 {
          flex-basis: auto !important;
          width: 100% !important;
          max-width: 100% !important;
        }

        body.codex-mobile-admin .bg-page.flex,
        body.codex-mobile-admin .items-center.flex {
          flex-wrap: wrap !important;
          align-items: flex-start !important;
        }

        body.codex-mobile-admin .el-form,
        body.codex-mobile-admin .el-form--inline {
          display: grid !important;
          grid-template-columns: 1fr !important;
          align-items: stretch !important;
          gap: 8px !important;
          width: 100% !important;
          max-width: 100% !important;
        }

        body.codex-mobile-admin .el-form .el-form-item,
        body.codex-mobile-admin .el-form--inline .el-form-item {
          display: flex !important;
          align-items: flex-start !important;
          width: 100% !important;
          max-width: 100% !important;
          min-width: 0 !important;
          margin-right: 0 !important;
          margin-bottom: 8px !important;
        }

        body.codex-mobile-admin .el-form-item__label {
          flex: 0 0 76px !important;
          width: 76px !important;
          min-width: 76px !important;
          max-width: 76px !important;
          padding-right: 8px !important;
          line-height: 1.5 !important;
          text-align: right !important;
          white-space: normal !important;
          overflow: hidden !important;
          text-overflow: ellipsis !important;
        }

        body.codex-mobile-admin .el-form-item__content {
          flex: 1 1 auto !important;
          display: flex !important;
          min-width: 0 !important;
          max-width: calc(100vw - 104px) !important;
          gap: 8px !important;
          align-items: center !important;
          line-height: 1.5 !important;
          white-space: normal !important;
          word-break: break-word !important;
        }

        body.codex-mobile-admin .el-input,
        body.codex-mobile-admin .el-select,
        body.codex-mobile-admin .el-date-editor,
        body.codex-mobile-admin .el-cascader,
        body.codex-mobile-admin .el-autocomplete,
        body.codex-mobile-admin .el-input-number,
        body.codex-mobile-admin .el-textarea {
          width: 100% !important;
          max-width: 100% !important;
          min-width: 0 !important;
        }

        body.codex-mobile-admin .el-input__wrapper,
        body.codex-mobile-admin .el-select__wrapper,
        body.codex-mobile-admin .el-textarea__inner {
          min-width: 0 !important;
          width: 100% !important;
        }

        body.codex-mobile-admin .el-button {
          min-height: 34px !important;
          margin-left: 0 !important;
          white-space: nowrap !important;
        }

        body.codex-mobile-admin .el-button + .el-button {
          margin-left: 8px !important;
        }

        body.codex-mobile-admin #codex-order-filter {
          display: grid !important;
          grid-template-columns: 1fr !important;
          width: 100% !important;
          max-width: 100% !important;
          gap: 8px !important;
          margin: 0 !important;
        }

        body.codex-mobile-admin #codex-order-filter .codex-field {
          display: flex !important;
          width: 100% !important;
          max-width: 100% !important;
          min-width: 0 !important;
        }

        body.codex-mobile-admin #codex-order-filter label {
          flex: 0 0 76px !important;
          width: 76px !important;
          text-align: right !important;
        }

        body.codex-mobile-admin #codex-order-filter select,
        body.codex-mobile-admin #codex-order-filter input,
        body.codex-mobile-admin #codex-order-filter button,
        body.codex-mobile-admin #codex-order-filter .codex-stat {
          flex: 1 1 auto !important;
          width: auto !important;
          min-width: 0 !important;
          max-width: calc(100vw - 104px) !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .el-table__header,
        body.codex-mobile-admin .codex-mobile-order-table .el-table__body,
        body.codex-mobile-admin .codex-mobile-order-table .el-table__footer {
          table-layout: fixed !important;
          width: 100% !important;
          min-width: 100% !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .el-table__header-wrapper,
        body.codex-mobile-admin .codex-mobile-order-table .el-table__body-wrapper,
        body.codex-mobile-admin .codex-mobile-order-table .el-scrollbar__wrap {
          overflow-x: hidden !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .el-table__cell {
          display: none !important;
          width: auto !important;
          min-width: 0 !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .codex-mobile-col-show {
          display: table-cell !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .codex-mobile-col-province {
          width: 82px !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .codex-mobile-col-name {
          width: 104px !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .codex-mobile-col-action {
          width: 72px !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .cell {
          padding: 0 6px !important;
          line-height: 1.35 !important;
          white-space: nowrap !important;
          word-break: keep-all !important;
          overflow: hidden !important;
          text-overflow: ellipsis !important;
        }

        body.codex-mobile-admin .codex-mobile-order-table .el-button,
        body.codex-mobile-admin .codex-mobile-order-table a {
          font-size: 13px !important;
          white-space: nowrap !important;
        }

        body.codex-mobile-admin .el-pagination {
          display: flex !important;
          flex-wrap: wrap !important;
          justify-content: flex-start !important;
          align-items: center !important;
          gap: 6px !important;
          width: 100% !important;
          max-width: 100% !important;
          padding: 8px 0 !important;
          white-space: normal !important;
        }

        body.codex-mobile-admin .el-pagination .el-pagination__sizes,
        body.codex-mobile-admin .el-pagination .el-pagination__jump {
          display: none !important;
        }

        body.codex-mobile-admin .justify-end,
        body.codex-mobile-admin .items-center.justify-end,
        body.codex-mobile-admin .flex.justify-end {
          justify-content: flex-start !important;
        }

        body.codex-mobile-admin .el-page-header {
          width: 100% !important;
          max-width: 100% !important;
        }

        body.codex-mobile-admin .el-page-header__content,
        body.codex-mobile-admin .el-page-header__left,
        body.codex-mobile-admin .el-page-header__title {
          white-space: normal !important;
          word-break: break-word !important;
          line-height: 1.35 !important;
        }

        body.codex-mobile-admin .codex-mobile-detail-meta {
          display: grid !important;
          grid-template-columns: 1fr !important;
          gap: 6px !important;
          width: 100% !important;
          max-width: 100% !important;
        }

        body.codex-mobile-admin .codex-mobile-detail-meta > * {
          min-width: 0 !important;
          max-width: 100% !important;
          white-space: normal !important;
          word-break: break-word !important;
          line-height: 1.45 !important;
        }

        body.codex-mobile-admin .bg-page.flex.p-4.mb-10,
        body.codex-mobile-admin .mb-10 {
          width: 100% !important;
          max-width: 100% !important;
          margin-bottom: 12px !important;
          padding: 10px !important;
          gap: 8px !important;
        }

        body.codex-mobile-admin .bg-page.flex.p-4.mb-10 .el-col {
          width: 100% !important;
          max-width: 100% !important;
          flex: 0 0 100% !important;
          text-align: left !important;
          align-items: flex-start !important;
        }

        body.codex-mobile-admin .el-dialog {
          width: 96vw !important;
          max-width: 96vw !important;
          margin: 2vh auto !important;
        }

        body.codex-mobile-admin .el-dialog__body {
          max-height: 76vh !important;
          overflow: auto !important;
          padding: 12px !important;
        }
      }
    `;
    document.head.appendChild(style);
  }

  function createField(labelText, control) {
    const field = document.createElement('span');
    field.className = 'codex-field';

    const label = document.createElement('label');
    label.textContent = labelText;

    field.append(label, control);
    return field;
  }


  function isMobileWidth() {
    return window.innerWidth <= MOBILE_MAX_WIDTH;
  }

  function addViewportMeta() {
    let meta = document.querySelector('meta[name="viewport"]');
    if (!meta) {
      meta = document.createElement('meta');
      meta.name = 'viewport';
      document.head.appendChild(meta);
    }
    meta.content = 'width=device-width, initial-scale=1, maximum-scale=1, viewport-fit=cover';
  }

  function headerText(cell) {
    return normalizeText(cell ? cell.textContent : '');
  }

  function markOrderTableColumns(table) {
    const headerCells = Array.from(table.querySelectorAll('.el-table__header-wrapper th'));
    if (!headerCells.length) {
      return;
    }

    const headers = headerCells.map(headerText);
    const hasOrderHeaders = headers.includes('\u6536\u4ef6\u4eba') && headers.includes('\u5bc4\u4ef6\u4eba') && headers.includes('\u64cd\u4f5c');
    if (!hasOrderHeaders) {
      table.classList.remove('codex-mobile-order-table');
      return;
    }

    table.classList.add('codex-mobile-order-table');

    const indexes = {
      province: headers.findIndex((text) => text === '\u7701\u4efd'),
      receiver: headers.findIndex((text) => text === '\u6536\u4ef6\u4eba'),
      sender: headers.findIndex((text) => text === '\u5bc4\u4ef6\u4eba'),
      action: headers.findIndex((text) => text === '\u64cd\u4f5c')
    };

    const classesByIndex = new Map();
    if (indexes.province >= 0) {
      classesByIndex.set(indexes.province, 'codex-mobile-col-province');
    }
    if (indexes.receiver >= 0) {
      classesByIndex.set(indexes.receiver, 'codex-mobile-col-name');
    }
    if (indexes.sender >= 0) {
      classesByIndex.set(indexes.sender, 'codex-mobile-col-name');
    }
    if (indexes.action >= 0) {
      classesByIndex.set(indexes.action, 'codex-mobile-col-action');
    }

    const applyToRows = (rows) => {
      rows.forEach((row) => {
        Array.from(row.children).forEach((cell, index) => {
          cell.classList.remove(
            'codex-mobile-col-show',
            'codex-mobile-col-first',
            'codex-mobile-col-province',
            'codex-mobile-col-name',
            'codex-mobile-col-action'
          );
          const extraClass = classesByIndex.get(index);
          if (extraClass) {
            cell.classList.add('codex-mobile-col-show', extraClass);
          }
        });
      });
    };

    applyToRows([headerCells[0].parentElement].filter(Boolean));
    table.querySelectorAll('.el-table__body-wrapper tbody, .el-scrollbar__view tbody').forEach((tbody) => {
      applyToRows(Array.from(tbody.querySelectorAll('tr')));
    });
  }

  function tuneOrderTables() {
    document.querySelectorAll('.el-table').forEach(markOrderTableColumns);
  }

  function tuneDetailMeta() {
    const mainText = normalizeText(document.body ? document.body.textContent : '');
    if (!mainText.includes('\u8ba2\u5355\u53f7') || !mainText.includes('\u4e0b\u5355\u65f6\u95f4')) {
      return;
    }

    Array.from(document.querySelectorAll('.el-card__body > div, .p-4 > div, main div')).forEach((el) => {
      if (el.classList.contains('codex-mobile-detail-meta')) {
        return;
      }

      const text = normalizeText(el.textContent);
      if (
        text.includes('\u8ba2\u5355\u53f7') &&
        text.includes('\u4e0b\u5355\u65f6\u95f4') &&
        text.length < 140 &&
        el.children.length >= 2
      ) {
        el.classList.add('codex-mobile-detail-meta');
      }
    });
  }

  function removeOldMobileMenuButton() {
    const button = document.getElementById('codex-mobile-menu-button');
    if (button) {
      button.remove();
    }
    const backdrop = document.getElementById('codex-mobile-menu-backdrop');
    if (backdrop) {
      backdrop.remove();
    }
    if (document.body) {
      document.body.classList.remove('codex-mobile-menu-open');
    }
  }

  function tuneMobileLayout() {
    if (!document.body) {
      return;
    }

    document.body.classList.toggle('codex-mobile-admin', isMobileWidth());
    removeOldMobileMenuButton();

    if (!isMobileWidth()) {
      return;
    }

    tuneOrderTables();
    tuneDetailMeta();
  }

  function scheduleMobileTune() {
    window.clearTimeout(mobileTuneTimer);
    mobileTuneTimer = window.setTimeout(tuneMobileLayout, 80);
  }

  function createControls() {
    if (panel && panel.isConnected) {
      return panel;
    }

    addStyle();

    panel = document.createElement('span');
    panel.id = 'codex-order-filter';

    provinceSelect = document.createElement('select');
    [
      ['gd', '\u5e7f\u4e1c\u7701'],
      ['not_gd', '\u975e\u5e7f\u4e1c\u7701']
    ].forEach(([value, label]) => {
      const option = document.createElement('option');
      option.value = value;
      option.textContent = label;
      provinceSelect.appendChild(option);
    });

    startInput = document.createElement('input');
    startInput.type = 'datetime-local';
    startInput.step = '3600';

    endInput = document.createElement('input');
    endInput.type = 'datetime-local';
    endInput.step = '3600';

    exportButton = document.createElement('button');
    exportButton.type = 'button';
    exportButton.className = 'codex-export-button';
    exportButton.textContent = '\u5bfc\u51fa\u51c6\u5907\u4e2d\u7167\u7247';
    exportButton.addEventListener('click', exportPreparedPhotos);

    addressExportButton = createAddressExportButton();

    statText = document.createElement('span');
    statText.className = 'codex-stat';

    panel.append(
      createField('\u7701\u4efd', provinceSelect),
      createField('\u5f00\u59cb\u5c0f\u65f6', startInput),
      createField('\u7ed3\u675f\u5c0f\u65f6', endInput),
      exportButton,
      addressExportButton,
      statText
    );

    [provinceSelect, startInput, endInput].forEach((control) => {
      control.addEventListener('input', () => {
        deactivateQuickShippedFilter();
        stopScanForControlEdit();
      });
      control.addEventListener('change', () => {
        saveControls();
        triggerRefresh();
      });
    });

    updateControlValues();
    return panel;
  }

  function mountControls() {
    if (!isOrderPage()) {
      document.getElementById(ADDRESS_EXPORT_DIALOG_ID)?.remove();
      document.getElementById(ADDRESS_EXPORT_STYLE_ID)?.remove();
      return;
    }
    if (!document.body || document.getElementById('codex-order-filter')) {
      return;
    }

    const queryButton = findButtonByText('\u67e5\u8be2');
    if (!queryButton) {
      return;
    }

    const controls = createControls();
    const queryItem = queryButton.closest('.el-form-item') || queryButton.parentElement;
    const parent = queryItem && queryItem.parentElement ? queryItem.parentElement : queryButton.parentElement;

    if (parent && queryItem) {
      parent.insertBefore(controls, queryItem);
    } else {
      queryButton.parentElement.insertBefore(controls, queryButton);
    }
  }

  function watchControls() {
    addStyle();
    mountControls();
    mountVersionBadge();
    mountQuickShippedButton();
    mountSingleOrderPhotoButton();

    let mountScheduled = false;
    const observer = new MutationObserver(() => {
      if (mountScheduled) return;
      mountScheduled = true;
      window.setTimeout(() => {
        mountScheduled = false;
        if (!document.getElementById('codex-order-filter')) {
          panel = null;
          provinceSelect = null;
          startInput = null;
          endInput = null;
          exportButton = null;
          addressExportButton = null;
          statText = null;
          mountControls();
        }
        mountVersionBadge();
      mountQuickShippedButton();
      mountSingleOrderPhotoButton();
      }, 0);
    });

    if (document.body) {
      observer.observe(document.body, {
        childList: true,
        subtree: true
      });
    }

    document.addEventListener('click', (event) => {
      if (!isOrderPage()) {
        return;
      }
      const button = event.target && event.target.closest ? event.target.closest('button') : null;
      const buttonText = button ? normalizeText(button.textContent) : '';
      if (quickShippedRange && button && button.id !== QUICK_SHIPPED_BUTTON_ID) {
        if (quickShippedNativeClick && button === findNativeShippedButton()) {
          quickShippedNativeClick = false;
        } else if (
          buttonText === '\u67e5\u8be2' ||
          /^(\u5df2\u4ed8|\u5f85\u53d1\u8d27|\u5df2\u53d1\u8d27|\u5df2\u5b8c\u6210)/.test(buttonText)
        ) {
          if (deactivateQuickShippedFilter()) {
            clearFilterCache();
          }
        }
      }
      if (buttonText === '\u67e5\u8be2') {
        clearFilterCache();
      }
      if (buttonText === '\u91cd\u7f6e') {
        deactivateQuickShippedFilter();
        resetControls();
        triggerRefresh();
      }
    }, true);
  }

  installFetchFilter();
  installXhrFilter();

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', watchControls, { once: true });
  } else {
    watchControls();
  }
})();

// ==Merged: Order Logistics Number Copy Tool==
(function () {
  'use strict';

  const LIST_PATH = '/order/lists';
  const DETAIL_PATH = '/order/detail';
  const TARGET_PROVINCE = '广东省';
  const SHIPPED_STATUS = '3';
  const SHIPPED_STATUS_NAME = '已发货';
  const SHIPPED_FILTERS = [
    { orderStatus: SHIPPED_STATUS, statusName: '', label: 'order_status=3' },
    { orderStatus: '', statusName: SHIPPED_STATUS_NAME, label: 'status_name=已发货' }
  ];
  const BYPASS_PARAM = '__codex_filter_passthrough';
  const PAGE_SIZE = 500;
  const COPY_GROUP_SIZE = 20;
  const DETAIL_FETCH_CONCURRENCY = 6;
  const REQUEST_TIMEOUT_MS = 15 * 1000;
  const MAX_PAGES = 300; // ponytail: raise this only if a selected time range can exceed 150000 orders.
  const TOOL_ID = 'codex-logistics-copy-tool';
  const BUTTON_ID = 'codex-logistics-copy-button';
  const nativeFetch = window.fetch ? window.fetch.bind(window) : null;
  const NativeXHR = window.XMLHttpRequest;
  let capturedToken = '';

  function normalizeText(value) {
    return String(value || '').replace(/\s+/g, '').trim();
  }

  function parseDateTime(value) {
    const text = String(value || '').trim();
    const match = text.match(/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2})(?::(\d{2})(?::(\d{2}))?)?)?/);
    if (!match) return null;
    return new Date(
      Number(match[1]),
      Number(match[2]) - 1,
      Number(match[3]),
      Number(match[4] || 0),
      Number(match[5] || 0),
      Number(match[6] || 0)
    ).getTime();
  }

  function parseLocalInput(value) {
    const text = String(value || '').trim();
    const match = text.match(/^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/);
    if (!match) return null;
    return new Date(
      Number(match[1]),
      Number(match[2]) - 1,
      Number(match[3]),
      Number(match[4]),
      Number(match[5]),
      0
    ).getTime();
  }

  function cleanToken(value) {
    return String(value || '').replace(/^Bearer\s+/i, '').trim();
  }

  function rememberToken(value) {
    const token = cleanToken(value);
    if (token) capturedToken = token;
    return token;
  }

  function tokenFromParsed(value, depth) {
    if (!value || depth > 4) return '';
    if (Array.isArray(value)) {
      for (const item of value) {
        const token = tokenFromParsed(item, depth + 1);
        if (token) return token;
      }
      return '';
    }
    if (typeof value !== 'object') return '';

    for (const [key, item] of Object.entries(value)) {
      if (/token|authorization/i.test(key) && typeof item === 'string' && item.trim()) {
        return cleanToken(item);
      }
    }
    for (const item of Object.values(value)) {
      const token = tokenFromParsed(item, depth + 1);
      if (token) return token;
    }
    return '';
  }

  function tokenFromStorageValue(value) {
    const text = String(value || '').trim();
    if (!text) return '';
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === 'object' && typeof parsed.value === 'string') {
        return cleanToken(parsed.value);
      }
      return tokenFromParsed(parsed, 0);
    } catch (error) {
      return '';
    }
  }

  function tokenFromStorage(storage) {
    if (!storage) return '';
    const directKeys = ['token', 'Token', 'admin_token', 'adminToken', 'Authorization', 'authorization'];
    for (const key of directKeys) {
      const value = storage.getItem(key);
      if (value) return cleanToken(value);
    }
    for (let index = 0; index < storage.length; index += 1) {
      const key = storage.key(index);
      if (!key) continue;
      const value = storage.getItem(key);
      if (/token|authorization/i.test(key) && value) {
        return tokenFromStorageValue(value) || cleanToken(value);
      }
      const token = tokenFromStorageValue(value);
      if (token) return token;
    }
    return '';
  }

  function authHeaders() {
    const headers = new Headers();
    const token = capturedToken || tokenFromStorage(localStorage) || tokenFromStorage(sessionStorage);
    if (token) headers.set('token', token);
    return headers;
  }

  function captureHeaders(headersLike) {
    if (!headersLike) return;
    try {
      const headers = new Headers(headersLike);
      const token = headers.get('token') || headers.get('authorization');
      if (token) rememberToken(token);
    } catch (error) {
      // Header shapes from app code can vary; storage fallback still works.
    }
  }

  function installTokenCapture() {
    if (nativeFetch && !window.fetch.__codexLogisticsTokenCapture) {
      const wrappedFetch = function (input, init) {
        if (input && typeof input === 'object' && input.headers) captureHeaders(input.headers);
        if (init && init.headers) captureHeaders(init.headers);
        return nativeFetch(input, init);
      };
      wrappedFetch.__codexLogisticsTokenCapture = true;
      window.fetch = wrappedFetch;
    }

    if (NativeXHR && !NativeXHR.__codexLogisticsTokenCapture) {
      const originalSetRequestHeader = NativeXHR.prototype.setRequestHeader;
      NativeXHR.prototype.setRequestHeader = function (key, value) {
        if (/^(token|authorization)$/i.test(String(key || ''))) rememberToken(value);
        return originalSetRequestHeader.apply(this, arguments);
      };
      NativeXHR.__codexLogisticsTokenCapture = true;
    }
  }

  function provinceOf(row) {
    return normalizeText(
      row.area_province ||
      row.province ||
      (row.addressInfo && (row.addressInfo.area_province || row.addressInfo.province))
    );
  }

  function splitNumbers(value) {
    return String(value || '')
      .split(/[\s,，;；|、]+/)
      .map((item) => item.trim())
      .filter(Boolean);
  }

  function looksLikeLogisticsNumber(value) {
    return /^[A-Za-z0-9]{5,80}$/.test(String(value || '').trim());
  }

  function logisticsNumbersOf(row) {
    const out = [
      row.out_delive_no,
      row.out_delivery_no,
      row.delive_no,
      row.delivery_no,
      row.express_no,
      row.logistics_no,
      row.tracking_no,
      row.waybill_no,
      row.deliveryInfo && row.deliveryInfo.out_delive_no,
      row.deliveryInfo && row.deliveryInfo.delivery_no
    ].flatMap(splitNumbers);
    return Array.from(new Set(out.filter(looksLikeLogisticsNumber)));
  }

  function orderIdOf(row) {
    return row && (row.id || row.order_id || row.orderId || row.order_no);
  }

  function matchesProvince(row, mode, customProvince) {
    const province = provinceOf(row);
    if (mode === 'all') return true;
    if (mode === 'gd') return province === TARGET_PROVINCE;
    if (mode === 'not_gd') return province !== TARGET_PROVINCE;
    return province === normalizeText(customProvince);
  }

  function isShippedRow(row) {
    const status = normalizeText(row.order_status || row.status || row.status_name || row.statusName);
    return !status || status === SHIPPED_STATUS || status === SHIPPED_STATUS_NAME;
  }

  function buildListUrl(pageNo, shippedFilter) {
    const params = new URLSearchParams({
      page_no: String(pageNo),
      page_size: String(PAGE_SIZE),
      order_no: '',
      order_type: '',
      transaction_id: '',
      out_delive_no: '',
      order_status: shippedFilter.orderStatus,
      pay_status: '',
      pay_type: '',
      user_id: '',
      message: '',
      is_delete: '',
      create_time: '',
      status_name: shippedFilter.statusName,
      remark: ''
    });
    params.set(BYPASS_PARAM, '1');
    params.set('_', String(Date.now()));
    return `${LIST_PATH}?${params.toString()}`;
  }

  async function fetchJson(url) {
    const controller = typeof AbortController === 'function' ? new AbortController() : null;
    const timer = controller ? window.setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS) : null;
    try {
      const response = await fetch(url, {
        method: 'GET',
        headers: authHeaders(),
        credentials: 'include',
        cache: 'no-store',
        signal: controller ? controller.signal : undefined
      });
      return response.json();
    } catch (error) {
      if (error && error.name === 'AbortError') {
        throw new Error('订单接口请求超时，请重试');
      }
      throw error;
    } finally {
      if (timer) {
        window.clearTimeout(timer);
      }
    }
  }

  async function fetchList(pageNo, shippedFilter) {
    const json = await fetchJson(buildListUrl(pageNo, shippedFilter));
    if (!json || json.code !== 1 || !json.data) {
      throw new Error((json && json.msg) || '订单列表读取失败');
    }
    return json.data;
  }

  async function fetchDetail(id) {
    if (!id) return null;
    const json = await fetchJson(`${DETAIL_PATH}?id=${encodeURIComponent(id)}`);
    return json && json.code === 1 ? json.data : null;
  }

  async function resolveShippedFilter() {
    for (const filter of SHIPPED_FILTERS) {
      const data = await fetchList(1, filter);
      if (Array.isArray(data.lists) && data.lists.length) return filter;
    }
    return SHIPPED_FILTERS[0];
  }

  async function collectLogisticsNumbers(filters, onProgress) {
    const seen = new Set();
    const numbers = [];
    let matchedOrders = 0;
    let missingNumbers = 0;
    let fetchedRows = 0;
    let sourceCount = 0;
    const shippedFilter = await resolveShippedFilter();

    for (let pageNo = 1; pageNo <= MAX_PAGES; pageNo += 1) {
      const data = await fetchList(pageNo, shippedFilter);
      const rows = Array.isArray(data.lists) ? data.lists : [];
      sourceCount = Number(data.count || sourceCount || 0);
      fetchedRows += rows.length;

      const matchedRows = rows.filter((row) => {
        const createdAt = parseDateTime(row.create_time);
        return isShippedRow(row) && createdAt !== null &&
          createdAt >= filters.startMs && createdAt <= filters.endMs &&
          matchesProvince(row, filters.provinceMode, filters.customProvince);
      });
      const pageNumbers = matchedRows.map(logisticsNumbersOf);
      let nextDetailIndex = 0;
      const fetchMissingDetails = async () => {
        while (nextDetailIndex < matchedRows.length) {
          const index = nextDetailIndex++;
          if (pageNumbers[index].length) continue;
          const orderId = orderIdOf(matchedRows[index]);
          if (orderId) {
            const detail = await fetchDetail(orderId);
            pageNumbers[index] = logisticsNumbersOf(detail || {});
          }
        }
      };
      await Promise.all(Array.from(
        { length: Math.min(DETAIL_FETCH_CONCURRENCY, matchedRows.length) }, fetchMissingDetails
      ));
      for (const rowNumbers of pageNumbers) {
        matchedOrders += 1;
        if (!rowNumbers.length) missingNumbers += 1;
        for (const number of rowNumbers) {
          if (seen.has(number)) continue;
          seen.add(number);
          numbers.push(number);
        }
      }

      onProgress(pageNo, sourceCount, matchedOrders, numbers.length, shippedFilter.label);

      if (!rows.length || rows.length < PAGE_SIZE || (sourceCount && fetchedRows >= sourceCount)) break;
      const lastCreatedAt = parseDateTime(rows[rows.length - 1].create_time);
      if (lastCreatedAt !== null && lastCreatedAt < filters.startMs) break;
    }

    return { numbers, matchedOrders, missingNumbers };
  }

  function setStatus(dialog, text) {
    dialog.querySelector('[data-role="status"]').textContent = text;
  }

  function copyText(text, root) {
    if (typeof GM_setClipboard === 'function') {
      GM_setClipboard(text, 'text');
      return Promise.resolve();
    }
    if (navigator.clipboard && window.isSecureContext) {
      return navigator.clipboard.writeText(text);
    }
    const textarea = document.createElement('textarea');
    textarea.value = text;
    textarea.style.position = 'fixed';
    textarea.style.left = '-9999px';
    (root || document.body).appendChild(textarea);
    textarea.focus();
    textarea.select();
    const ok = document.execCommand('copy');
    textarea.remove();
    if (!ok) throw new Error('复制失败，请手动复制文本框内容');
    return Promise.resolve();
  }

  function chunkNumbers(numbers) {
    const groups = [];
    for (let index = 0; index < numbers.length; index += COPY_GROUP_SIZE) {
      groups.push(numbers.slice(index, index + COPY_GROUP_SIZE));
    }
    return groups;
  }

  function groupedOutputText(groups) {
    return groups.map((group, index) => {
      return `第 ${index + 1} 组（${group.length} 条）\n${group.join('\n')}`;
    }).join('\n\n');
  }

  async function copyGroup(dialog, index) {
    const groups = dialog.__codexLogisticsGroups || [];
    const group = groups[index] || [];
    if (!group.length) {
      setStatus(dialog, '没有可复制的分组');
      return;
    }
    await copyText(group.join('\n'), dialog);
    setStatus(dialog, `已复制第 ${index + 1} 组，共 ${group.length} 条`);
  }

  function renderGroupButtons(dialog, groups) {
    dialog.__codexLogisticsGroups = groups;
    const box = dialog.querySelector('[data-role="groups"]');
    if (!box) return;
    box.innerHTML = '';
    groups.forEach((group, index) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'codex-group-button';
      button.textContent = `复制第 ${index + 1} 组（${group.length} 条）`;
      button.addEventListener('click', () => {
        copyGroup(dialog, index).catch((error) => setStatus(dialog, error.message || String(error)));
      });
      box.appendChild(button);
    });
  }

  function styleText() {
    return `
      #${BUTTON_ID} {
        position: fixed;
        left: 16px;
        bottom: 18px;
        z-index: 99998;
        height: 36px;
        padding: 0 14px;
        border: 0;
        border-radius: 6px;
        background: #2563eb;
        color: #fff;
        font-size: 14px;
        cursor: pointer;
        box-shadow: 0 6px 18px rgba(37, 99, 235, .22);
      }
      #${TOOL_ID} {
        position: fixed;
        top: 50%;
        left: 50%;
        transform: translate(-50%, -50%);
        margin: 0;
        width: min(760px, calc(100vw - 32px));
        max-height: calc(100vh - 32px);
        overflow: auto;
        border: 0;
        border-radius: 8px;
        padding: 0;
        color: #111827;
      }
      #${TOOL_ID}::backdrop {
        background: rgba(15, 23, 42, .38);
      }
      #${TOOL_ID} form {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 14px;
        padding: 18px;
      }
      #${TOOL_ID} h2 {
        grid-column: 1 / -1;
        margin: 0;
        font-size: 18px;
      }
      #${TOOL_ID} label {
        display: grid;
        gap: 6px;
        font-size: 13px;
      }
      #${TOOL_ID} input,
      #${TOOL_ID} select,
      #${TOOL_ID} textarea {
        width: 100%;
        min-width: 0;
        box-sizing: border-box;
        border: 1px solid #d1d5db;
        border-radius: 6px;
        padding: 8px 10px;
        font-size: 14px;
      }
      #${TOOL_ID} textarea {
        grid-column: 1 / -1;
        min-height: 220px;
        resize: vertical;
        font-family: Consolas, monospace;
      }
      #${TOOL_ID} .codex-actions {
        grid-column: 1 / -1;
        display: flex;
        align-items: center;
        gap: 10px;
        flex-wrap: wrap;
      }
      #${TOOL_ID} .codex-groups {
        grid-column: 1 / -1;
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
      }
      #${TOOL_ID} button {
        height: 34px;
        border: 1px solid #d1d5db;
        border-radius: 6px;
        background: #fff;
        padding: 0 12px;
        cursor: pointer;
      }
      #${TOOL_ID} [data-action="run"] {
        border-color: #2563eb;
        background: #2563eb;
        color: #fff;
      }
      #${TOOL_ID} .codex-group-button {
        border-color: #16a34a;
        color: #166534;
      }
      #${TOOL_ID} [data-role="status"] {
        margin-left: auto;
        color: #2563eb;
        font-size: 13px;
      }
      @media (max-width: 640px) {
        #${TOOL_ID} form { grid-template-columns: 1fr; }
      }
    `;
  }

  function dialogHtml() {
    return `
      <form method="dialog">
        <h2>物流号复制工具</h2>
        <label>开始时间
          <input type="datetime-local" name="start" required>
        </label>
        <label>结束时间
          <input type="datetime-local" name="end" required>
        </label>
        <label>省份
          <select name="provinceMode">
            <option value="gd">广东省</option>
            <option value="not_gd">非广东省</option>
            <option value="all">全部省份</option>
            <option value="custom">自定义省份</option>
          </select>
        </label>
        <label>自定义省份
          <input type="text" name="customProvince" placeholder="例如：浙江省">
        </label>
        <textarea name="output" readonly placeholder="这里会显示物流号，每行一个"></textarea>
        <div class="codex-groups" data-role="groups"></div>
        <div class="codex-actions">
          <button type="button" data-action="run">查询并分组</button>
          <button type="button" data-action="copy">复制第 1 组</button>
          <button type="button" data-action="close">关闭</button>
          <span data-role="status">请选择时间范围</span>
        </div>
      </form>
    `;
  }

  function readFilters(dialog) {
    const form = dialog.querySelector('form');
    const fields = form.elements;
    const startMs = parseLocalInput(fields.start.value);
    const endMs = parseLocalInput(fields.end.value);
    if (startMs === null || endMs === null) throw new Error('请选择开始和结束时间');
    if (endMs < startMs) throw new Error('结束时间不能早于开始时间');
    if (fields.provinceMode.value === 'custom' && !normalizeText(fields.customProvince.value)) {
      throw new Error('请输入自定义省份');
    }
    return {
      startMs,
      endMs,
      provinceMode: fields.provinceMode.value,
      customProvince: fields.customProvince.value
    };
  }

  async function runTool(dialog) {
    const form = dialog.querySelector('form');
    const fields = form.elements;
    const runButton = dialog.querySelector('[data-action="run"]');
    runButton.disabled = true;
    fields.output.value = '';
    renderGroupButtons(dialog, []);
    try {
      const filters = readFilters(dialog);
      setStatus(dialog, '正在扫描已发货订单...');
      const result = await collectLogisticsNumbers(filters, (pageNo, sourceCount, matched, copied) => {
        const totalPages = sourceCount ? Math.ceil(sourceCount / PAGE_SIZE) : '?';
        setStatus(dialog, `扫描 ${pageNo}/${totalPages}，匹配 ${matched} 单，物流号 ${copied} 个`);
      });
      const groups = chunkNumbers(result.numbers);
      renderGroupButtons(dialog, groups);
      fields.output.value = groupedOutputText(groups);
      if (groups.length === 1) {
        await copyGroup(dialog, 0);
        setStatus(dialog, `已复制 ${result.numbers.length} 个物流号，匹配 ${result.matchedOrders} 单，缺物流号 ${result.missingNumbers} 单`);
      } else {
        setStatus(dialog, `共 ${result.numbers.length} 个物流号，已分 ${groups.length} 组；请手动复制，每组最多 ${COPY_GROUP_SIZE} 条`);
      }
    } catch (error) {
      setStatus(dialog, error.message || String(error));
    } finally {
      runButton.disabled = false;
    }
  }

  function mount() {
    const onOrderPage = /\/admin123\/finance\/order(?:$|[/?#])/.test(location.href);
    if (!document.body) return;
    if (!onOrderPage) {
      document.getElementById(BUTTON_ID)?.remove();
      document.getElementById(TOOL_ID)?.remove();
      document.getElementById(`${TOOL_ID}-style`)?.remove();
      return;
    }
    if (document.getElementById(BUTTON_ID)) return;

    const style = document.createElement('style');
    style.id = `${TOOL_ID}-style`;
    style.textContent = styleText();
    document.head.appendChild(style);

    const dialog = document.createElement('dialog');
    dialog.id = TOOL_ID;
    dialog.innerHTML = dialogHtml();
    document.body.appendChild(dialog);

    const button = document.createElement('button');
    button.id = BUTTON_ID;
    button.type = 'button';
    button.textContent = '物流号工具';
    document.body.appendChild(button);

    button.addEventListener('click', () => {
      if (typeof dialog.showModal === 'function') dialog.showModal();
      else dialog.setAttribute('open', '');
    });
    dialog.querySelector('[data-action="close"]').addEventListener('click', () => dialog.close());
    dialog.querySelector('[data-action="run"]').addEventListener('click', () => runTool(dialog));
    dialog.querySelector('[data-action="copy"]').addEventListener('click', async () => {
      try {
        await copyGroup(dialog, 0);
      } catch (error) {
        setStatus(dialog, error.message || String(error));
      }
    });
  }

  window.__codexLogisticsToolSelfCheck = function () {
    const row = { create_time: '2026-06-09 15:30:00', area_province: '广东省', status_name: '已发货', out_delive_no: 'SF12345，SF67890' };
    console.assert(parseDateTime(row.create_time) === new Date(2026, 5, 9, 15, 30, 0).getTime(), 'date parse');
    console.assert(matchesProvince(row, 'gd', ''), 'province match');
    console.assert(isShippedRow(row), 'shipped match');
    console.assert(logisticsNumbersOf(row).join('|') === 'SF12345|SF67890', 'number split');
    console.assert(chunkNumbers(Array.from({ length: 21 }, (_, index) => String(index))).every((group) => group.length <= COPY_GROUP_SIZE), 'copy group size');
  };

  installTokenCapture();
  mount();
  window.setInterval(mount, 1000);
})();

