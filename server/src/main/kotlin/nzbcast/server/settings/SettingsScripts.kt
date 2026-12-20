package nzbcast.server.settings

/** Vanilla JavaScript for sectioned tabs, dynamic indexer/block lists, inline validation, and live tests. */
internal const val SETTINGS_SCRIPT = """
(function () {
  var SECTION_CATALOG = 'catalog';
  var SECTION_INDEXERS = 'indexers';
  var SECTION_USENET = 'usenet';
  var SECTION_ACCESS = 'access';
  var INDEXERS_ERROR_FIELD = 'INDEXERS';
  var ENDPOINT_TEST_TMDB = '/settings/test/tmdb';
  var ENDPOINT_TEST_OMDB = '/settings/test/omdb';
  var ENDPOINT_TEST_INDEXER = '/settings/test/indexer';
  var ENDPOINT_TEST_USENET = '/settings/test/usenet';
  var INDEXER_PARTS = ['SOURCE_SLOT', 'NAME', 'URL', 'API_KEY', 'TIMEOUT', 'ENABLED'];
  var BLOCK_PARTS = ['SOURCE_SLOT', 'HOST', 'PORT', 'TLS', 'USER', 'PASS', 'CONNECTIONS', 'ENABLED'];

  var form = document.getElementById('settings-form');
  if (!form) return;

  var tabs = Array.prototype.slice.call(document.querySelectorAll('[data-tab]'));
  var panels = Array.prototype.slice.call(document.querySelectorAll('[data-tab-panel]'));
  var validTabs = tabs.map(function (tab) { return tab.dataset.tab; });

  function activateTab(tabId, updateHash) {
    if (validTabs.indexOf(tabId) === -1) tabId = SECTION_CATALOG;
    tabs.forEach(function (tab) {
      var active = tab.dataset.tab === tabId;
      tab.classList.toggle('active', active);
      tab.setAttribute('aria-selected', active ? 'true' : 'false');
    });
    panels.forEach(function (panel) {
      panel.hidden = panel.dataset.tabPanel !== tabId;
    });
    if (updateHash && window.history && window.history.replaceState) {
      window.history.replaceState(null, '', '#' + tabId);
    }
  }

  tabs.forEach(function (tab) {
    tab.addEventListener('click', function () {
      activateTab(tab.dataset.tab, true);
    });
  });

  var initialTab = form.dataset.initialTab || '';
  var hashTab = (window.location.hash || '').replace(/^#/, '');
  if (initialTab && validTabs.indexOf(initialTab) !== -1) {
    activateTab(initialTab, false);
  } else if (hashTab && validTabs.indexOf(hashTab) !== -1) {
    activateTab(hashTab, false);
  } else {
    activateTab(SECTION_CATALOG, false);
  }

  window.addEventListener('hashchange', function () {
    var nextHash = (window.location.hash || '').replace(/^#/, '');
    if (nextHash && validTabs.indexOf(nextHash) !== -1) activateTab(nextHash, false);
  });

  var indexerList = document.getElementById('indexer-list');
  var indexerTemplate = document.getElementById('indexer-template');
  var addIndexerButton = document.getElementById('add-indexer');
  var blockList = document.getElementById('block-list');
  var blockTemplate = document.getElementById('block-template');
  var addBlockButton = document.getElementById('add-block');
  var blocksEmpty = document.getElementById('blocks-empty');

  function indexerPrefix(slot) {
    return slot === 1 ? 'NEWZNAB_' : 'NEWZNAB_' + slot + '_';
  }

  function blockPrefix(slot) {
    return 'USENET_BLOCK_' + slot + '_';
  }

  function updateIndexerCardTitle(card, slot) {
    var titleElement = card.querySelector('[data-card-title]');
    if (!titleElement) return;
    var nameInput = card.querySelector('[data-part="NAME"]');
    var urlInput = card.querySelector('[data-part="URL"]');
    var name = nameInput ? nameInput.value.trim() : '';
    var url = urlInput ? urlInput.value.trim() : '';
    titleElement.textContent = name || url || ('Indexer #' + slot);
  }

  function updateBlockCardTitle(card, slot) {
    var titleElement = card.querySelector('[data-card-title]');
    if (!titleElement) return;
    var hostInput = card.querySelector('[data-part="HOST"]');
    var host = hostInput ? hostInput.value.trim() : '';
    titleElement.textContent = host || ('Block Server #' + slot);
  }

  function updateCardListButtonStates(list, cardSelector, removeSelector, emptyElement) {
    if (!list) return [];
    var cards = Array.prototype.slice.call(list.querySelectorAll(cardSelector));
    if (emptyElement) emptyElement.hidden = cards.length > 0;
    cards.forEach(function (card, index) {
      var moveUpButton = card.querySelector('[data-move-up]');
      var moveDownButton = card.querySelector('[data-move-down]');
      if (moveUpButton) moveUpButton.disabled = index === 0;
      if (moveDownButton) moveDownButton.disabled = index === cards.length - 1;
      if (removeSelector) {
        var removeButton = card.querySelector(removeSelector);
        if (removeButton) removeButton.disabled = cards.length <= 1;
      }
    });
    return cards;
  }

  function renumberCardList(options) {
    var cards = updateCardListButtonStates(
      options.list,
      options.cardSelector,
      options.removeSelector,
      options.emptyElement
    );
    cards.forEach(function (card, index) {
      var slot = index + 1;
      var prefix = options.prefixForSlot(slot);
      var badge = card.querySelector('[data-priority]');
      if (badge) badge.textContent = '#' + slot;
      options.updateTitle(card, slot);

      options.parts.forEach(function (part) {
        var element = card.querySelector('[data-part="' + part + '"]');
        if (element) {
          element.name = prefix + part;
          if (part !== 'SOURCE_SLOT') element.id = prefix + part;
        }
        var hiddenInput = card.querySelector('[data-part="' + part + '_HIDDEN"]');
        if (hiddenInput) hiddenInput.name = prefix + part;
        var labelElement = card.querySelector('[data-for-part="' + part + '"]');
        if (labelElement) labelElement.htmlFor = prefix + part;
        var errorElement = card.querySelector('[data-error-part="' + part + '"]');
        if (errorElement) errorElement.dataset.errorFor = prefix + part;
      });

      var clearCheckbox = card.querySelector('[data-part="' + options.clearPart + '"]');
      if (clearCheckbox) {
        clearCheckbox.name = 'CLEAR_' + prefix + options.clearSuffix;
        clearCheckbox.id = 'CLEAR_' + prefix + options.clearSuffix;
        clearCheckbox.dataset.clearTarget = prefix + options.clearSuffix;
      }
      var clearLabelElement = card.querySelector('[data-for-part="' + options.clearPart + '"]');
      if (clearLabelElement) clearLabelElement.htmlFor = 'CLEAR_' + prefix + options.clearSuffix;
    });
  }

  function renumberIndexers() {
    renumberCardList({
      list: indexerList,
      cardSelector: '[data-indexer-card]',
      removeSelector: '[data-remove-indexer]',
      emptyElement: null,
      prefixForSlot: indexerPrefix,
      updateTitle: updateIndexerCardTitle,
      parts: INDEXER_PARTS,
      clearPart: 'CLEAR_API_KEY',
      clearSuffix: 'API_KEY'
    });
  }

  function renumberBlocks() {
    renumberCardList({
      list: blockList,
      cardSelector: '[data-block-card]',
      removeSelector: null,
      emptyElement: blocksEmpty,
      prefixForSlot: blockPrefix,
      updateTitle: updateBlockCardTitle,
      parts: BLOCK_PARTS,
      clearPart: 'CLEAR_PASS',
      clearSuffix: 'PASS'
    });
  }

  function updateButtonStatesOnly() {
    updateCardListButtonStates(indexerList, '[data-indexer-card]', '[data-remove-indexer]', null);
    updateCardListButtonStates(blockList, '[data-block-card]', null, blocksEmpty);
  }
  updateButtonStatesOnly();

  if (addIndexerButton && indexerTemplate && indexerList) {
    addIndexerButton.addEventListener('click', function () {
      var clone = indexerTemplate.content.firstElementChild.cloneNode(true);
      indexerList.appendChild(clone);
      renumberIndexers();
      clearFieldError(INDEXERS_ERROR_FIELD);
      var urlInput = clone.querySelector('[data-part="URL"]');
      if (urlInput) urlInput.focus();
    });
  }

  if (addBlockButton && blockTemplate && blockList) {
    addBlockButton.addEventListener('click', function () {
      var clone = blockTemplate.content.firstElementChild.cloneNode(true);
      blockList.appendChild(clone);
      renumberBlocks();
      var hostInput = clone.querySelector('[data-part="HOST"]');
      if (hostInput) hostInput.focus();
    });
  }

  function failOptionalInteger(fieldId, message, resultElement) {
    if (fieldId) setFieldError(fieldId, message);
    refreshSectionBadges();
    if (resultElement) {
      resultElement.hidden = false;
      resultElement.className = 'test-result fail';
      resultElement.textContent = message;
    }
    return false;
  }

  function parseOptionalInteger(raw, minimum, maximum, fieldId, message, resultElement) {
    if (!raw) {
      if (fieldId) clearFieldError(fieldId);
      refreshSectionBadges();
      return null;
    }
    if (!/^\d+$/.test(raw)) {
      return failOptionalInteger(fieldId, message, resultElement);
    }
    var number = Number(raw);
    if (!isFinite(number) || number < minimum || number > maximum) {
      return failOptionalInteger(fieldId, message, resultElement);
    }
    if (fieldId) clearFieldError(fieldId);
    refreshSectionBadges();
    return number;
  }

  function moveCard(card, beforeNode, renumber) {
    if (!card || !beforeNode) return false;
    card.parentElement.insertBefore(card, beforeNode);
    renumber();
    return true;
  }

  form.addEventListener('click', function (event) {
    var target = event.target;
    var moveUpButton = target.closest('[data-move-up]');
    if (moveUpButton) {
      var indexerUpCard = moveUpButton.closest('[data-indexer-card]');
      if (indexerUpCard) moveCard(indexerUpCard, indexerUpCard.previousElementSibling, renumberIndexers);
      var blockUpCard = moveUpButton.closest('[data-block-card]');
      if (blockUpCard) moveCard(blockUpCard, blockUpCard.previousElementSibling, renumberBlocks);
      return;
    }

    var moveDownButton = target.closest('[data-move-down]');
    if (moveDownButton) {
      var indexerDownCard = moveDownButton.closest('[data-indexer-card]');
      if (indexerDownCard && indexerDownCard.nextElementSibling) {
        moveCard(indexerDownCard.nextElementSibling, indexerDownCard, renumberIndexers);
      }
      var blockDownCard = moveDownButton.closest('[data-block-card]');
      if (blockDownCard && blockDownCard.nextElementSibling) {
        moveCard(blockDownCard.nextElementSibling, blockDownCard, renumberBlocks);
      }
      return;
    }

    var removeIndexerButton = target.closest('[data-remove-indexer]');
    if (removeIndexerButton) {
      var remainingCards = indexerList.querySelectorAll('[data-indexer-card]');
      if (remainingCards.length <= 1) {
        setFieldError(INDEXERS_ERROR_FIELD, 'At least one indexer is required.');
        refreshSectionBadges();
        return;
      }
      removeIndexerButton.closest('[data-indexer-card]').remove();
      renumberIndexers();
      clearFieldError(INDEXERS_ERROR_FIELD);
      refreshSectionBadges();
      return;
    }

    var removeBlockButton = target.closest('[data-remove-block]');
    if (removeBlockButton) {
      removeBlockButton.closest('[data-block-card]').remove();
      renumberBlocks();
      refreshSectionBadges();
      return;
    }

    var testTmdbButton = target.closest('[data-test="tmdb"]');
    if (testTmdbButton) {
      var tokenInput = document.getElementById('TMDB_READ_TOKEN');
      var typedToken = tokenInput ? tokenInput.value.trim() : '';
      var hasSavedToken = tokenInput && tokenInput.dataset.hasSaved === '1';
      runTest(
        testTmdbButton,
        document.getElementById('test-result-tmdb'),
        ENDPOINT_TEST_TMDB,
        { token: typedToken ? tokenInput.value : null, useSaved: !typedToken && hasSavedToken }
      );
      return;
    }

    var testOmdbButton = target.closest('[data-test="omdb"]');
    if (testOmdbButton) {
      var omdbInput = document.getElementById('OMDB_API_KEY');
      var clearOmdbCheckbox = document.getElementById('CLEAR_OMDB_API_KEY');
      var omdbCleared = Boolean(clearOmdbCheckbox && clearOmdbCheckbox.checked);
      var omdbTyped = omdbInput ? omdbInput.value.trim() : '';
      var omdbHasSaved = omdbInput && omdbInput.dataset.hasSaved === '1';
      runTest(
        testOmdbButton,
        document.getElementById('test-result-omdb'),
        ENDPOINT_TEST_OMDB,
        {
          apiKey: omdbCleared ? null : (omdbTyped ? omdbInput.value : null),
          useSaved: !omdbCleared && !omdbTyped && omdbHasSaved
        }
      );
      return;
    }

    var testIndexerButton = target.closest('[data-test-indexer]');
    if (testIndexerButton) {
      renumberIndexers();
      var testIndexerCard = testIndexerButton.closest('[data-indexer-card]');
      var indexerResultElement = testIndexerCard.querySelector('[data-test-result]');
      var indexerUrl = testIndexerCard.querySelector('[data-part="URL"]').value.trim();
      var indexerKeyInput = testIndexerCard.querySelector('[data-part="API_KEY"]');
      var indexerClearCheckbox = testIndexerCard.querySelector('[data-part="CLEAR_API_KEY"]');
      var indexerCleared = Boolean(indexerClearCheckbox && indexerClearCheckbox.checked);
      var indexerTypedKey = indexerKeyInput ? indexerKeyInput.value : '';
      var indexerHasSaved = testIndexerCard.dataset.savedHasKey === '1';
      var indexerSourceRaw = testIndexerCard.querySelector('[data-part="SOURCE_SLOT"]').value.trim();
      var indexerSavedSlot = (!indexerCleared && indexerHasSaved && /^\d+$/.test(indexerSourceRaw))
        ? Number(indexerSourceRaw)
        : null;
      var indexerTimeoutInput = testIndexerCard.querySelector('[data-part="TIMEOUT"]');
      var indexerTimeoutRaw = indexerTimeoutInput ? indexerTimeoutInput.value.trim() : '';
      var indexerTimeout = parseOptionalInteger(
        indexerTimeoutRaw,
        3,
        120,
        indexerTimeoutInput ? indexerTimeoutInput.id : '',
        'Timeout must be between 3 and 120 seconds.',
        indexerResultElement
      );
      if (indexerTimeout === false) return;
      runTest(
        testIndexerButton,
        indexerResultElement,
        ENDPOINT_TEST_INDEXER,
        {
          url: indexerUrl,
          apiKey: indexerCleared ? null : (indexerTypedKey.trim() ? indexerTypedKey : null),
          savedSlot: indexerSavedSlot,
          timeoutSeconds: indexerTimeout
        }
      );
      return;
    }

    var testUsenetPrimaryButton = target.closest('[data-test-usenet="primary"]');
    if (testUsenetPrimaryButton) {
      var primaryResultElement = document.getElementById('test-result-usenet-primary');
      var primaryHost = document.getElementById('USENET_HOST').value.trim();
      var primaryPortRaw = document.getElementById('USENET_PORT').value.trim();
      var primaryPort = parseOptionalInteger(
        primaryPortRaw,
        1,
        65535,
        'USENET_PORT',
        'Port must be a whole number from 1 to 65535.',
        primaryResultElement
      );
      if (primaryPort === false) return;
      var primaryTls = document.getElementById('USENET_TLS').checked;
      var primaryUsername = document.getElementById('USENET_USER').value;
      var primaryPasswordInput = document.getElementById('USENET_PASS');
      var primaryPassword = primaryPasswordInput ? primaryPasswordInput.value : '';
      var primaryClearCheckbox = document.getElementById('CLEAR_USENET_PASS');
      var primaryCleared = Boolean(primaryClearCheckbox && primaryClearCheckbox.checked);
      var primaryHasSaved = primaryPasswordInput && primaryPasswordInput.dataset.hasSaved === '1';
      var useSavedPrimary = !primaryCleared && !primaryPassword.trim() && primaryHasSaved;
      runTest(
        testUsenetPrimaryButton,
        primaryResultElement,
        ENDPOINT_TEST_USENET,
        {
          host: primaryHost,
          port: primaryPort,
          tls: primaryTls,
          username: primaryUsername.trim() ? primaryUsername : null,
          password: primaryCleared ? null : (primaryPassword.trim() ? primaryPassword : null),
          savedKind: useSavedPrimary ? 'primary' : null,
          savedSlot: null
        }
      );
      return;
    }

    var testUsenetBlockButton = target.closest('[data-test-block]');
    if (testUsenetBlockButton) {
      renumberBlocks();
      var testBlockCard = testUsenetBlockButton.closest('[data-block-card]');
      var blockResultElement = testBlockCard.querySelector('[data-test-result]');
      var blockHost = testBlockCard.querySelector('[data-part="HOST"]').value.trim();
      var blockPortInput = testBlockCard.querySelector('[data-part="PORT"]');
      var blockPortRaw = blockPortInput ? blockPortInput.value.trim() : '';
      var blockPort = parseOptionalInteger(
        blockPortRaw,
        1,
        65535,
        blockPortInput ? blockPortInput.id : '',
        'Port must be a whole number from 1 to 65535.',
        blockResultElement
      );
      if (blockPort === false) return;
      var blockTls = testBlockCard.querySelector('[data-part="TLS"]').checked;
      var blockUsername = testBlockCard.querySelector('[data-part="USER"]').value;
      var blockPasswordInput = testBlockCard.querySelector('[data-part="PASS"]');
      var blockPassword = blockPasswordInput ? blockPasswordInput.value : '';
      var blockClearCheckbox = testBlockCard.querySelector('[data-part="CLEAR_PASS"]');
      var blockCleared = Boolean(blockClearCheckbox && blockClearCheckbox.checked);
      var blockHasSaved = testBlockCard.dataset.savedHasPass === '1';
      var blockSourceRaw = testBlockCard.querySelector('[data-part="SOURCE_SLOT"]').value.trim();
      var blockSavedSlot = (!blockCleared && !blockPassword.trim() && blockHasSaved && /^\d+$/.test(blockSourceRaw))
        ? Number(blockSourceRaw)
        : null;
      runTest(
        testUsenetBlockButton,
        blockResultElement,
        ENDPOINT_TEST_USENET,
        {
          host: blockHost,
          port: blockPort,
          tls: blockTls,
          username: blockUsername.trim() ? blockUsername : null,
          password: blockCleared ? null : (blockPassword.trim() ? blockPassword : null),
          savedKind: blockSavedSlot !== null ? 'block' : null,
          savedSlot: blockSavedSlot
        }
      );
    }
  });

  function runTest(button, resultElement, endpoint, payload) {
    if (!resultElement) return;
    button.disabled = true;
    resultElement.hidden = false;
    resultElement.className = 'test-result loading';
    resultElement.textContent = 'Testing...';
    fetch(endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    })
      .then(function (response) {
        return response.json().then(function (data) {
          return { status: response.status, data: data };
        });
      })
      .then(function (responsePayload) {
        var data = responsePayload.data || {};
        var suffix = typeof data.latencyMs === 'number' ? ' (' + data.latencyMs + ' ms)' : '';
        resultElement.className = 'test-result ' + (data.ok ? 'ok' : 'fail');
        resultElement.textContent = (data.message || 'Done.') + suffix;
      })
      .catch(function () {
        resultElement.className = 'test-result fail';
        resultElement.textContent = 'Request failed. Check server connection.';
      })
      .then(function () {
        button.disabled = false;
      });
  }

  form.addEventListener('change', function (event) {
    var target = event.target;
    if (target.id === 'USENET_TLS' || target.dataset.part === 'TLS') {
      target.dataset.tlsManual = '1';
      return;
    }
    if (target.dataset.part === 'ENABLED' && indexerList && target.closest('[data-indexer-card]')) {
      var anyEnabled = Array.prototype.slice.call(
        indexerList.querySelectorAll('[data-indexer-card] [data-part="ENABLED"]')
      ).some(function (checkbox) { return checkbox.checked; });
      if (anyEnabled) {
        clearFieldError(INDEXERS_ERROR_FIELD);
        refreshSectionBadges();
      }
      return;
    }
    if (target.type !== 'checkbox' || !target.dataset.clearTarget || !target.checked) return;
    var group = target.closest('.field-group');
    var secretInput = (group && group.querySelector('input[type="password"]')) ||
      document.getElementById(target.dataset.clearTarget);
    if (secretInput) secretInput.value = '';
  });

  form.addEventListener('input', function (event) {
    var target = event.target;
    if (target.id === 'USENET_PORT') {
      var primaryTlsCheckbox = document.getElementById('USENET_TLS');
      if (primaryTlsCheckbox && primaryTlsCheckbox.dataset.tlsManual !== '1') {
        primaryTlsCheckbox.checked = target.value.trim() !== '119';
      }
    } else if (target.dataset.part === 'PORT') {
      var portBlockCard = target.closest('[data-block-card]');
      var blockTlsCheckbox = portBlockCard ? portBlockCard.querySelector('[data-part="TLS"]') : null;
      if (blockTlsCheckbox && blockTlsCheckbox.dataset.tlsManual !== '1') {
        blockTlsCheckbox.checked = target.value.trim() !== '119';
      }
    }

    var indexerCard = target.closest('[data-indexer-card]');
    if (indexerCard && (target.dataset.part === 'NAME' || target.dataset.part === 'URL')) {
      var indexerCards = Array.prototype.slice.call(indexerList.querySelectorAll('[data-indexer-card]'));
      updateIndexerCardTitle(indexerCard, indexerCards.indexOf(indexerCard) + 1);
    }

    var blockCard = target.closest('[data-block-card]');
    if (blockCard && target.dataset.part === 'HOST') {
      var blockCards = Array.prototype.slice.call(blockList.querySelectorAll('[data-block-card]'));
      updateBlockCardTitle(blockCard, blockCards.indexOf(blockCard) + 1);
    }

    if (target.type === 'password' && target.value.length > 0) {
      var clearCheckbox = document.getElementById('CLEAR_' + target.id);
      if (!clearCheckbox && target.closest('.field-group')) {
        clearCheckbox = target.closest('.field-group').querySelector('input[type="checkbox"][data-clear-target]');
      }
      if (clearCheckbox && clearCheckbox.checked) clearCheckbox.checked = false;
    }

    if (target.id) {
      clearFieldError(target.id);
      if (target.id === 'NZBCAST_PASSWORD') clearFieldError('NZBCAST_PASSWORD_CONFIRM');
      refreshSectionBadges();
    }
  });

  function hasLineBreak(value) {
    return /[\r\n]/.test(value || '');
  }

  function hasControlCharacters(value) {
    return /[\u0000-\u001f\u007f]/.test(value || '');
  }

  function isValidHttpUrl(value) {
    if (!value || /\s/.test(value) || hasControlCharacters(value)) return false;
    if (!/^https?:\/\//i.test(value)) return false;
    var authority = value.replace(/^https?:\/\//i, '').split(/[\/?#]/)[0];
    if (/[^\x00-\x7f]/.test(authority)) return false;
    try {
      var uri = new URL(value);
      if (uri.protocol !== 'http:' && uri.protocol !== 'https:') return false;
      if (!uri.hostname) return false;
      var strippedHost = uri.hostname.replace(/^\[|\]$/g, '');
      if (!isValidHostOrIp(strippedHost)) return false;
      if (uri.port !== '') {
        var portNumber = Number(uri.port);
        if (!/^\d+$/.test(uri.port) || portNumber < 1 || portNumber > 65535) return false;
      }
      return true;
    } catch (_) {
      return false;
    }
  }

  function isValidIpv4(value) {
    var parts = value.split('.');
    if (parts.length !== 4) return false;
    return parts.every(function (part) {
      if (!/^\d{1,3}$/.test(part)) return false;
      var number = Number(part);
      return number >= 0 && number <= 255;
    });
  }

  function isValidBareIpv6(value) {
    var zoneIndex = value.indexOf('%');
    var address = value;
    if (zoneIndex >= 0) {
      var zone = value.slice(zoneIndex + 1);
      if (!zone || !/^[0-9a-zA-Z._-]+$/.test(zone)) return false;
      address = value.slice(0, zoneIndex);
    }
    if (!address) return false;
    if (address.charAt(0) === ':' && address.slice(0, 2) !== '::') return false;
    if (address.charAt(address.length - 1) === ':' && address.slice(-2) !== '::') return false;
    var halves = address.split('::');
    if (halves.length > 2) return false;
    var hasCompression = halves.length === 2;
    var left = halves[0] ? halves[0].split(':') : [];
    var right = (halves.length === 2 && halves[1]) ? halves[1].split(':') : [];
    var tailGroups = right.length > 0 ? right : left;
    var lastTail = tailGroups.length > 0 ? tailGroups[tailGroups.length - 1] : '';
    var hasEmbeddedIpv4 = lastTail.indexOf('.') !== -1;
    var hexGroups;
    if (hasEmbeddedIpv4) {
      if (!isValidIpv4(lastTail)) return false;
      hexGroups = right.length > 0
        ? left.concat(right.slice(0, -1))
        : left.slice(0, -1);
    } else {
      hexGroups = left.concat(right);
    }
    if (hexGroups.some(function (group) { return !/^[0-9a-fA-F]{1,4}$/.test(group); })) return false;
    var totalGroups = hexGroups.length + (hasEmbeddedIpv4 ? 2 : 0);
    return hasCompression ? totalGroups < 8 : totalGroups === 8;
  }

  function isValidHostname(value) {
    if (value.charAt(0) === '.' || value.charAt(value.length - 1) === '.') return false;
    if (/^\d+$/.test(value)) return false;
    var labels = value.split('.');
    return labels.every(function (label) {
      return label.length >= 1 && label.length <= 63 &&
        /^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$/.test(label);
    });
  }

  function isValidHostOrIp(value) {
    if (!value || value.length > 253) return false;
    if (/\s/.test(value) || hasControlCharacters(value)) return false;
    if (value.indexOf('://') !== -1 || /[\/?#@\[\]]/.test(value)) return false;
    if (value.indexOf(':') !== -1) return isValidBareIpv6(value);
    if (/^[0-9.]+$/.test(value) && value.indexOf('.') !== -1) return isValidIpv4(value);
    return isValidHostname(value);
  }

  function clearFieldError(fieldName) {
    var errorElement = form.querySelector('[data-error-for="' + fieldName + '"]');
    if (!errorElement) return;
    errorElement.textContent = '';
    errorElement.hidden = true;
    var group = errorElement.closest('.field-group') || errorElement.closest('label');
    if (group) group.classList.remove('field-invalid');
  }

  function setFieldError(fieldName, message) {
    var errorElement = form.querySelector('[data-error-for="' + fieldName + '"]');
    if (!errorElement) return;
    errorElement.textContent = message;
    errorElement.hidden = false;
    var group = errorElement.closest('.field-group') || errorElement.closest('label');
    if (group) group.classList.add('field-invalid');
  }

  function clearAllErrors() {
    form.querySelectorAll('[data-error-for]').forEach(function (element) {
      element.textContent = '';
      element.hidden = true;
    });
    form.querySelectorAll('.field-invalid').forEach(function (element) {
      element.classList.remove('field-invalid');
    });
    var clientBanner = document.getElementById('client-error-banner');
    if (clientBanner) clientBanner.hidden = true;
    var serverBanner = document.getElementById('server-error-banner');
    if (serverBanner) serverBanner.hidden = true;
  }

  function refreshSectionBadges() {
    validTabs.forEach(function (tabId) {
      var panel = document.querySelector('[data-tab-panel="' + tabId + '"]');
      var badge = document.querySelector('[data-tab-badge="' + tabId + '"]');
      if (!panel || !badge) return;
      var count = 0;
      panel.querySelectorAll('[data-error-for]').forEach(function (element) {
        if (!element.hidden && element.textContent.trim().length > 0) count++;
      });
      badge.hidden = count === 0;
      badge.textContent = String(count);
    });
  }

  function validateForm() {
    renumberIndexers();
    renumberBlocks();
    clearAllErrors();
    var errors = [];

    function addError(field, section, message) {
      errors.push({ field: field, section: section, message: message });
    }

    function validateIntegerRange(raw, field, section, label, minimum, maximum, customMessage) {
      if (hasLineBreak(raw)) {
        addError(field, section, label + ' must not contain line breaks.');
        return;
      }
      var trimmed = (raw || '').trim();
      if (!trimmed) return;
      var rangeMessage = customMessage || (label + ' must be a whole number from ' + minimum + ' to ' + maximum + '.');
      if (!/^\d+$/.test(trimmed)) {
        addError(field, section, rangeMessage);
        return;
      }
      var number = Number(trimmed);
      if (number < minimum || number > maximum) {
        addError(field, section, rangeMessage);
      }
    }

    function validateHostField(rawHost, field, requiredMessage) {
      if (hasLineBreak(rawHost) || hasControlCharacters(rawHost)) {
        addError(field, SECTION_USENET, 'Host must not contain control characters.');
        return;
      }
      var trimmed = (rawHost || '').trim();
      if (!trimmed) {
        addError(field, SECTION_USENET, requiredMessage);
        return;
      }
      if (!isValidHostOrIp(trimmed)) {
        addError(field, SECTION_USENET, 'Enter a valid hostname or IP without a port or scheme.');
      }
    }

    function validateIndexerUrl(urlValue, field) {
      if (hasLineBreak(urlValue)) {
        addError(field, SECTION_INDEXERS, 'Indexer URL must not contain line breaks.');
        return;
      }
      var trimmedUrl = urlValue.trim();
      if (!trimmedUrl) {
        addError(field, SECTION_INDEXERS, 'Indexer URL is required.');
        return;
      }
      if (!isValidHttpUrl(trimmedUrl)) {
        addError(field, SECTION_INDEXERS, 'Enter a valid http:// or https:// URL.');
      }
    }

    function validateIndexerApiKey(card, prefix, trimmedUrl) {
      var apiKeyValue = card.querySelector('[data-part="API_KEY"]').value;
      if (hasLineBreak(apiKeyValue)) {
        addError(prefix + 'API_KEY', SECTION_INDEXERS, 'API key must not contain line breaks.');
        return;
      }
      var clearCheckbox = card.querySelector('[data-part="CLEAR_API_KEY"]');
      var cleared = Boolean(clearCheckbox && clearCheckbox.checked);
      var hasSaved = card.dataset.savedHasKey === '1';
      var savedUrl = (card.dataset.savedUrl || '').trim();
      var sourceSlot = card.querySelector('[data-part="SOURCE_SLOT"]').value.trim();
      var hasTypedKey = !cleared && apiKeyValue.trim().length > 0;
      var hasRetainedKey = !cleared && apiKeyValue.trim().length === 0 &&
        hasSaved && sourceSlot.length > 0 && trimmedUrl === savedUrl;
      if (hasTypedKey || hasRetainedKey) return;
      var urlChanged = hasSaved && sourceSlot.length > 0 && savedUrl !== trimmedUrl;
      addError(
        prefix + 'API_KEY',
        SECTION_INDEXERS,
        urlChanged ? 'Enter an API key for the new indexer URL.' : 'Indexer API key is required.'
      );
    }

    function validateIndexerCard(card, index) {
      var prefix = indexerPrefix(index + 1);
      var nameValue = card.querySelector('[data-part="NAME"]').value;
      var urlValue = card.querySelector('[data-part="URL"]').value;
      var timeoutValue = card.querySelector('[data-part="TIMEOUT"]').value;
      if (hasLineBreak(nameValue)) {
        addError(prefix + 'NAME', SECTION_INDEXERS, 'Indexer name must not contain line breaks.');
      }
      validateIndexerUrl(urlValue, prefix + 'URL');
      validateIndexerApiKey(card, prefix, urlValue.trim());
      validateIntegerRange(
        timeoutValue,
        prefix + 'TIMEOUT',
        SECTION_INDEXERS,
        'Timeout',
        3,
        120,
        'Timeout must be between 3 and 120 seconds.'
      );
    }

    function validateBlockCard(card, index) {
      var prefix = blockPrefix(index + 1);
      var blockHost = card.querySelector('[data-part="HOST"]').value;
      var blockPort = card.querySelector('[data-part="PORT"]').value;
      var blockUsername = card.querySelector('[data-part="USER"]').value;
      var blockPassword = card.querySelector('[data-part="PASS"]').value;
      var blockConnections = card.querySelector('[data-part="CONNECTIONS"]').value;

      validateHostField(blockHost, prefix + 'HOST', 'Block server host is required.');
      validateIntegerRange(blockPort, prefix + 'PORT', SECTION_USENET, 'Port', 1, 65535);
      if (hasLineBreak(blockUsername)) {
        addError(prefix + 'USER', SECTION_USENET, 'Username must not contain line breaks.');
      }
      if (hasLineBreak(blockPassword)) {
        addError(prefix + 'PASS', SECTION_USENET, 'Password must not contain line breaks.');
      }
      validateIntegerRange(blockConnections, prefix + 'CONNECTIONS', SECTION_USENET, 'Connections', 1, 200);
    }

    function validateHostnamesField(hostnamesValue) {
      if (hasLineBreak(hostnamesValue) || hasControlCharacters(hostnamesValue)) {
        addError('NZBCAST_HOSTNAMES', SECTION_ACCESS, 'Hostnames must not contain control characters.');
        return;
      }
      if (!hostnamesValue.trim()) return;
      var tokens = hostnamesValue.split(/[,\s]+/).map(function (token) { return token.trim(); }).filter(Boolean);
      var badToken = tokens.find(function (token) { return !isValidHostOrIp(token); });
      if (badToken) {
        addError('NZBCAST_HOSTNAMES', SECTION_ACCESS, 'Invalid hostname or IP address: ' + badToken + '.');
      }
    }

    var tmdbInput = document.getElementById('TMDB_READ_TOKEN');
    var tmdbValue = tmdbInput ? tmdbInput.value : '';
    if (hasLineBreak(tmdbValue)) {
      addError('TMDB_READ_TOKEN', SECTION_CATALOG, 'TMDB token must not contain line breaks.');
    } else if (!tmdbValue.trim() && (!tmdbInput || tmdbInput.dataset.hasSaved !== '1')) {
      addError('TMDB_READ_TOKEN', SECTION_CATALOG, 'TMDB read access token is required.');
    }
    var omdbInput = document.getElementById('OMDB_API_KEY');
    if (omdbInput && hasLineBreak(omdbInput.value)) {
      addError('OMDB_API_KEY', SECTION_CATALOG, 'OMDb API key must not contain line breaks.');
    }

    var indexerCards = Array.prototype.slice.call(indexerList.querySelectorAll('[data-indexer-card]'));
    if (indexerCards.length === 0) {
      addError(INDEXERS_ERROR_FIELD, SECTION_INDEXERS, 'At least one indexer is required.');
    } else if (!indexerCards.some(function (card) {
      var checkbox = card.querySelector('[data-part="ENABLED"]');
      return checkbox && checkbox.checked;
    })) {
      addError(INDEXERS_ERROR_FIELD, SECTION_INDEXERS, 'At least one indexer must be enabled.');
    }
    indexerCards.forEach(validateIndexerCard);

    validateHostField(document.getElementById('USENET_HOST').value, 'USENET_HOST', 'Usenet host is required.');
    validateIntegerRange(
      document.getElementById('USENET_PORT').value,
      'USENET_PORT',
      SECTION_USENET,
      'Port',
      1,
      65535
    );
    if (hasLineBreak(document.getElementById('USENET_USER').value)) {
      addError('USENET_USER', SECTION_USENET, 'Username must not contain line breaks.');
    }
    if (hasLineBreak(document.getElementById('USENET_PASS').value)) {
      addError('USENET_PASS', SECTION_USENET, 'Password must not contain line breaks.');
    }
    validateIntegerRange(
      document.getElementById('USENET_CONNECTIONS').value,
      'USENET_CONNECTIONS',
      SECTION_USENET,
      'Connections',
      1,
      200
    );

    var blockCards = Array.prototype.slice.call(blockList.querySelectorAll('[data-block-card]'));
    blockCards.forEach(validateBlockCard);

    var passwordValue = document.getElementById('NZBCAST_PASSWORD').value;
    var passwordConfirmValue = document.getElementById('NZBCAST_PASSWORD_CONFIRM').value;
    if (hasLineBreak(passwordValue)) {
      addError('NZBCAST_PASSWORD', SECTION_ACCESS, 'Password must not contain line breaks.');
    }
    if (hasLineBreak(passwordConfirmValue)) {
      addError('NZBCAST_PASSWORD_CONFIRM', SECTION_ACCESS, 'Password confirmation must not contain line breaks.');
    }
    if ((passwordValue.trim().length > 0 || passwordConfirmValue.trim().length > 0) &&
        passwordValue.trim() !== passwordConfirmValue.trim()) {
      addError('NZBCAST_PASSWORD_CONFIRM', SECTION_ACCESS, 'Passwords do not match.');
    }
    validateHostnamesField(document.getElementById('NZBCAST_HOSTNAMES').value);

    errors.forEach(function (error) {
      setFieldError(error.field, error.message);
    });
    refreshSectionBadges();

    if (errors.length > 0) {
      var clientBanner = document.getElementById('client-error-banner');
      if (clientBanner) clientBanner.hidden = false;
      activateTab(errors[0].section, false);
      var firstField = document.getElementById(errors[0].field);
      if (firstField) firstField.focus();
      return false;
    }
    return true;
  }

  var CHECK_SVG =
    '<svg viewBox="0 0 16 16" width="16" height="16" fill="none" stroke="currentColor" ' +
    'stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M3.5 8.5L6.5 11.5L12.5 4.5"/></svg>';
  var CROSS_SVG =
    '<svg viewBox="0 0 16 16" width="16" height="16" fill="none" stroke="currentColor" ' +
    'stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">' +
    '<path d="M4 4L12 12M12 4L4 12"/></svg>';

  function bindHealthButtons() {
    var buttons = Array.prototype.slice.call(document.querySelectorAll('[data-health-check]'));
    buttons.forEach(function (button) {
      button.addEventListener('click', function () {
        var endpoint = button.dataset.healthCheck || '/health';
        var icon = button.querySelector('[data-health-icon]');
        button.disabled = true;
        button.title = 'Checking health...';
        if (icon) {
          icon.className = 'health-icon is-loading';
          icon.innerHTML = '';
        }
        fetch(endpoint, { method: 'GET', cache: 'no-store' })
          .then(function (response) {
            return response.text().then(function (body) {
              var statusText = (body || '').trim();
              var healthy = response.ok && statusText.toLowerCase() === 'ok';
              if (icon) {
                icon.className = 'health-icon ' + (healthy ? 'is-ok' : 'is-fail');
                icon.innerHTML = healthy ? CHECK_SVG : CROSS_SVG;
              }
              button.title = healthy
                ? 'Server is healthy (ok)'
                : ('Server health: ' + (statusText || ('HTTP ' + response.status)));
            });
          })
          .catch(function () {
            if (icon) {
              icon.className = 'health-icon is-fail';
              icon.innerHTML = CROSS_SVG;
            }
            button.title = 'Could not reach server';
          })
          .finally(function () {
            button.disabled = false;
          });
      });
    });
  }

  function formatCount(count, singular) {
    return count === 1 ? ('1 ' + singular) : (count + ' ' + singular + 's');
  }

  function bindResetFailedButton() {
    var button = document.querySelector('[data-reset-failed]');
    if (!button) return;
    button.addEventListener('click', function () {
      var endpoint = button.dataset.resetFailed || '/settings/reset-failed';
      var counts = document.getElementById('failed-counts');
      var status = document.getElementById('reset-failed-status');
      button.disabled = true;
      if (status) {
        status.className = 'test-result';
        status.textContent = 'Clearing...';
      }
      fetch(endpoint, { method: 'POST', cache: 'no-store' })
        .then(function (response) {
          if (!response.ok) throw new Error('HTTP ' + response.status);
          return response.json();
        })
        .then(function (data) {
          if (counts) {
            counts.textContent =
              formatCount(data.failedCount || 0, 'failed release') + ', ' +
              formatCount(data.unavailableCount || 0, 'unavailable title');
          }
          if (status) {
            status.className = 'test-result ok';
            status.textContent = 'Cleared.';
          }
        })
        .catch(function () {
          if (status) {
            status.className = 'test-result error';
            status.textContent = 'Could not clear failed releases.';
          }
        })
        .finally(function () {
          button.disabled = false;
        });
    });
  }

  bindHealthButtons();
  bindResetFailedButton();

  form.addEventListener('submit', function (event) {
    if (!validateForm()) {
      event.preventDefault();
    }
  });
})();
""".trimIndent()
