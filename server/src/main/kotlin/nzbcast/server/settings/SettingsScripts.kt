package nzbcast.server.settings

/** Vanilla JavaScript for sectioned tabs, dynamic indexer/block lists, inline validation, and live tests. */
internal val SETTINGS_SCRIPT = """
(function () {
  var SECTION_CATALOG = '${SettingsSection.CATALOG.id}';
  var SECTION_INDEXERS = '${SettingsSection.INDEXERS.id}';
  var SECTION_USENET = '${SettingsSection.USENET.id}';
  var SECTION_ACCESS = '${SettingsSection.ACCESS.id}';
  var INDEXERS_ERROR_FIELD = '$INDEXERS_ERROR_FIELD';
  var ENDPOINT_TEST_TMDB = '$PATH_TEST_TMDB';
  var ENDPOINT_TEST_OMDB = '$PATH_TEST_OMDB';
  var ENDPOINT_TEST_INDEXER = '$PATH_TEST_INDEXER';
  var ENDPOINT_TEST_USENET = '$PATH_TEST_USENET';
  var INDEXER_PARTS = [
    '$SUFFIX_SOURCE_SLOT', '$SUFFIX_NAME', '$SUFFIX_URL', '$SUFFIX_API_KEY', '$SUFFIX_TIMEOUT', '$SUFFIX_ENABLED'
  ];
  var BLOCK_PARTS = [
    '$SUFFIX_SOURCE_SLOT', '$SUFFIX_HOST', '$SUFFIX_PORT', '$SUFFIX_TLS',
    '$SUFFIX_USER', '$SUFFIX_PASS', '$SUFFIX_CONNECTIONS', '$SUFFIX_ENABLED'
  ];

  var form = document.getElementById('${SettingsHtml.Id.SETTINGS_FORM}');
  if (!form) return;

  var tabs = Array.prototype.slice.call(document.querySelectorAll('[${SettingsHtml.Attr.DATA_TAB}]'));
  var panels = Array.prototype.slice.call(document.querySelectorAll('[${SettingsHtml.Attr.DATA_TAB_PANEL}]'));
  var validTabs = tabs.map(function (tab) { return tab.dataset.tab; });

  function activateTab(tabId, updateHash) {
    if (validTabs.indexOf(tabId) === -1) tabId = SECTION_CATALOG;
    tabs.forEach(function (tab) {
      var active = tab.dataset.tab === tabId;
      tab.classList.toggle('${SettingsHtml.Css.ACTIVE}', active);
      tab.setAttribute('${SettingsHtml.Attr.ARIA_SELECTED}', active ? 'true' : 'false');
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

  var indexerList = document.getElementById('${SettingsHtml.Id.INDEXER_LIST}');
  var indexerTemplate = document.getElementById('${SettingsHtml.Id.INDEXER_TEMPLATE}');
  var addIndexerButton = document.getElementById('${SettingsHtml.Id.ADD_INDEXER}');
  var blockList = document.getElementById('${SettingsHtml.Id.BLOCK_LIST}');
  var blockTemplate = document.getElementById('${SettingsHtml.Id.BLOCK_TEMPLATE}');
  var addBlockButton = document.getElementById('${SettingsHtml.Id.ADD_BLOCK}');
  var blocksEmpty = document.getElementById('${SettingsHtml.Id.BLOCKS_EMPTY}');

  function indexerPrefix(slot) {
    return slot === 1 ? '$INDEXER_PREFIX' : '$INDEXER_PREFIX' + slot + '_';
  }

  function blockPrefix(slot) {
    return '$BLOCK_PREFIX' + slot + '_';
  }

  function updateIndexerCardTitle(card, slot) {
    var titleElement = card.querySelector('[${SettingsHtml.Attr.DATA_CARD_TITLE}]');
    if (!titleElement) return;
    var nameInput = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_NAME"]');
    var urlInput = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_URL"]');
    var name = nameInput ? nameInput.value.trim() : '';
    var url = urlInput ? urlInput.value.trim() : '';
    titleElement.textContent = name || url || ('Indexer #' + slot);
  }

  function updateBlockCardTitle(card, slot) {
    var titleElement = card.querySelector('[${SettingsHtml.Attr.DATA_CARD_TITLE}]');
    if (!titleElement) return;
    var hostInput = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_HOST"]');
    var host = hostInput ? hostInput.value.trim() : '';
    titleElement.textContent = host || ('Block Server #' + slot);
  }

  function updateCardListButtonStates(list, cardSelector, removeSelector, emptyElement) {
    if (!list) return [];
    var cards = Array.prototype.slice.call(list.querySelectorAll(cardSelector));
    if (emptyElement) emptyElement.hidden = cards.length > 0;
    cards.forEach(function (card, index) {
      var moveUpButton = card.querySelector('[${SettingsHtml.Attr.DATA_MOVE_UP}]');
      var moveDownButton = card.querySelector('[${SettingsHtml.Attr.DATA_MOVE_DOWN}]');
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
      var badge = card.querySelector('[${SettingsHtml.Attr.DATA_PRIORITY}]');
      if (badge) badge.textContent = '#' + slot;
      options.updateTitle(card, slot);

      options.parts.forEach(function (part) {
        var element = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="' + part + '"]');
        if (element) {
          element.name = prefix + part;
          if (part !== '$SUFFIX_SOURCE_SLOT') element.id = prefix + part;
        }
        var hiddenSel = '[${SettingsHtml.Attr.DATA_PART}="' + part + '${SettingsHtml.Doc.HIDDEN_PART_SUFFIX}"]';
        var hiddenInput = card.querySelector(hiddenSel);
        if (hiddenInput) hiddenInput.name = prefix + part;
        var labelElement = card.querySelector('[${SettingsHtml.Attr.DATA_FOR_PART}="' + part + '"]');
        if (labelElement) labelElement.htmlFor = prefix + part;
        var errorElement = card.querySelector('[${SettingsHtml.Attr.DATA_ERROR_PART}="' + part + '"]');
        if (errorElement) errorElement.dataset.errorFor = prefix + part;
      });

      var clearCheckbox = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="' + options.clearPart + '"]');
      if (clearCheckbox) {
        clearCheckbox.name = '$CLEAR_PREFIX' + prefix + options.clearSuffix;
        clearCheckbox.id = '$CLEAR_PREFIX' + prefix + options.clearSuffix;
        clearCheckbox.dataset.clearTarget = prefix + options.clearSuffix;
      }
      var clearLabelSel = '[${SettingsHtml.Attr.DATA_FOR_PART}="' + options.clearPart + '"]';
      var clearLabelElement = card.querySelector(clearLabelSel);
      if (clearLabelElement) clearLabelElement.htmlFor = '$CLEAR_PREFIX' + prefix + options.clearSuffix;
    });
  }

  function renumberIndexers() {
    renumberCardList({
      list: indexerList,
      cardSelector: '[${SettingsHtml.Attr.DATA_INDEXER_CARD}]',
      removeSelector: '[${SettingsHtml.Attr.DATA_REMOVE_INDEXER}]',
      emptyElement: null,
      prefixForSlot: indexerPrefix,
      updateTitle: updateIndexerCardTitle,
      parts: INDEXER_PARTS,
      clearPart: '$PART_CLEAR_API_KEY',
      clearSuffix: '$SUFFIX_API_KEY'
    });
  }

  function renumberBlocks() {
    renumberCardList({
      list: blockList,
      cardSelector: '[${SettingsHtml.Attr.DATA_BLOCK_CARD}]',
      removeSelector: null,
      emptyElement: blocksEmpty,
      prefixForSlot: blockPrefix,
      updateTitle: updateBlockCardTitle,
      parts: BLOCK_PARTS,
      clearPart: '$PART_CLEAR_PASS',
      clearSuffix: '$SUFFIX_PASS'
    });
  }

  function updateButtonStatesOnly() {
    var indexerCardSel = '[${SettingsHtml.Attr.DATA_INDEXER_CARD}]';
    var removeIndexerSel = '[${SettingsHtml.Attr.DATA_REMOVE_INDEXER}]';
    updateCardListButtonStates(indexerList, indexerCardSel, removeIndexerSel, null);
    updateCardListButtonStates(blockList, '[${SettingsHtml.Attr.DATA_BLOCK_CARD}]', null, blocksEmpty);
  }
  updateButtonStatesOnly();

  if (addIndexerButton && indexerTemplate && indexerList) {
    addIndexerButton.addEventListener('click', function () {
      var clone = indexerTemplate.content.firstElementChild.cloneNode(true);
      indexerList.appendChild(clone);
      renumberIndexers();
      clearFieldError(INDEXERS_ERROR_FIELD);
      var urlInput = clone.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_URL"]');
      if (urlInput) urlInput.focus();
    });
  }

  if (addBlockButton && blockTemplate && blockList) {
    addBlockButton.addEventListener('click', function () {
      var clone = blockTemplate.content.firstElementChild.cloneNode(true);
      blockList.appendChild(clone);
      renumberBlocks();
      var hostInput = clone.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_HOST"]');
      if (hostInput) hostInput.focus();
    });
  }

  function failOptionalInteger(fieldId, message, resultElement) {
    if (fieldId) setFieldError(fieldId, message);
    refreshSectionBadges();
    if (resultElement) {
      resultElement.hidden = false;
      resultElement.className = '${SettingsHtml.Css.TEST_RESULT_FAIL}';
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
    var moveUpButton = target.closest('[${SettingsHtml.Attr.DATA_MOVE_UP}]');
    if (moveUpButton) {
      var indexerUpCard = moveUpButton.closest('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]');
      if (indexerUpCard) moveCard(indexerUpCard, indexerUpCard.previousElementSibling, renumberIndexers);
      var blockUpCard = moveUpButton.closest('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]');
      if (blockUpCard) moveCard(blockUpCard, blockUpCard.previousElementSibling, renumberBlocks);
      return;
    }

    var moveDownButton = target.closest('[${SettingsHtml.Attr.DATA_MOVE_DOWN}]');
    if (moveDownButton) {
      var indexerDownCard = moveDownButton.closest('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]');
      if (indexerDownCard && indexerDownCard.nextElementSibling) {
        moveCard(indexerDownCard.nextElementSibling, indexerDownCard, renumberIndexers);
      }
      var blockDownCard = moveDownButton.closest('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]');
      if (blockDownCard && blockDownCard.nextElementSibling) {
        moveCard(blockDownCard.nextElementSibling, blockDownCard, renumberBlocks);
      }
      return;
    }

    var removeIndexerButton = target.closest('[${SettingsHtml.Attr.DATA_REMOVE_INDEXER}]');
    if (removeIndexerButton) {
      var remainingCards = indexerList.querySelectorAll('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]');
      if (remainingCards.length <= 1) {
        setFieldError(INDEXERS_ERROR_FIELD, 'At least one indexer is required.');
        refreshSectionBadges();
        return;
      }
      removeIndexerButton.closest('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]').remove();
      renumberIndexers();
      clearFieldError(INDEXERS_ERROR_FIELD);
      refreshSectionBadges();
      return;
    }

    var removeBlockButton = target.closest('[${SettingsHtml.Attr.DATA_REMOVE_BLOCK}]');
    if (removeBlockButton) {
      removeBlockButton.closest('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]').remove();
      renumberBlocks();
      refreshSectionBadges();
      return;
    }

    var testTmdbButton = target.closest('[${SettingsHtml.Attr.DATA_TEST}="${SettingsHtml.Doc.TEST_KIND_TMDB}"]');
    if (testTmdbButton) {
      var tokenInput = document.getElementById('$KEY_TMDB_READ_TOKEN');
      var typedToken = tokenInput ? tokenInput.value.trim() : '';
      var hasSavedToken = tokenInput && tokenInput.dataset.hasSaved === '$FLAG_TRUE';
      runTest(
        testTmdbButton,
        document.getElementById('${SettingsHtml.Id.TEST_RESULT_TMDB}'),
        ENDPOINT_TEST_TMDB,
        { token: typedToken ? tokenInput.value : null, useSaved: !typedToken && hasSavedToken }
      );
      return;
    }

    var testOmdbButton = target.closest('[${SettingsHtml.Attr.DATA_TEST}="${SettingsHtml.Doc.TEST_KIND_OMDB}"]');
    if (testOmdbButton) {
      var omdbInput = document.getElementById('$KEY_OMDB_API_KEY');
      var clearOmdbCheckbox = document.getElementById('${KEY_OMDB_API_KEY.clearKey()}');
      var omdbCleared = Boolean(clearOmdbCheckbox && clearOmdbCheckbox.checked);
      var omdbTyped = omdbInput ? omdbInput.value.trim() : '';
      var omdbHasSaved = omdbInput && omdbInput.dataset.hasSaved === '$FLAG_TRUE';
      runTest(
        testOmdbButton,
        document.getElementById('${SettingsHtml.Id.TEST_RESULT_OMDB}'),
        ENDPOINT_TEST_OMDB,
        {
          apiKey: omdbCleared ? null : (omdbTyped ? omdbInput.value : null),
          useSaved: !omdbCleared && !omdbTyped && omdbHasSaved
        }
      );
      return;
    }

    var testIndexerButton = target.closest('[${SettingsHtml.Attr.DATA_TEST_INDEXER}]');
    if (testIndexerButton) {
      renumberIndexers();
      var testIndexerCard = testIndexerButton.closest('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]');
      var indexerResultElement = testIndexerCard.querySelector('[${SettingsHtml.Attr.DATA_TEST_RESULT}]');
      var indexerUrl = testIndexerCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_URL"]').value.trim();
      var indexerKeyInput = testIndexerCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_API_KEY"]');
      var clearKeySel = '[${SettingsHtml.Attr.DATA_PART}="$PART_CLEAR_API_KEY"]';
      var indexerClearCheckbox = testIndexerCard.querySelector(clearKeySel);
      var indexerCleared = Boolean(indexerClearCheckbox && indexerClearCheckbox.checked);
      var indexerTypedKey = indexerKeyInput ? indexerKeyInput.value : '';
      var indexerHasSaved = testIndexerCard.dataset.savedHasKey === '$FLAG_TRUE';
      var sourceSlotSel = '[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_SOURCE_SLOT"]';
      var indexerSourceRaw = testIndexerCard.querySelector(sourceSlotSel).value.trim();
      var indexerSavedSlot = (!indexerCleared && indexerHasSaved && /^\d+$/.test(indexerSourceRaw))
        ? Number(indexerSourceRaw)
        : null;
      var indexerTimeoutInput = testIndexerCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_TIMEOUT"]');
      var indexerTimeoutRaw = indexerTimeoutInput ? indexerTimeoutInput.value.trim() : '';
      var indexerTimeout = parseOptionalInteger(
        indexerTimeoutRaw,
        $MIN_INDEXER_TIMEOUT_SECONDS,
        $MAX_INDEXER_TIMEOUT_SECONDS,
        indexerTimeoutInput ? indexerTimeoutInput.id : '',
        'Timeout must be between $MIN_INDEXER_TIMEOUT_SECONDS and $MAX_INDEXER_TIMEOUT_SECONDS seconds.',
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

    var testUsenetPrimarySel =
      '[${SettingsHtml.Attr.DATA_TEST_USENET}="${SettingsHtml.Doc.TEST_KIND_PRIMARY_USENET}"]';
    var testUsenetPrimaryButton = target.closest(testUsenetPrimarySel);
    if (testUsenetPrimaryButton) {
      var primaryResultElement = document.getElementById('${SettingsHtml.Id.TEST_RESULT_USENET_PRIMARY}');
      var primaryHost = document.getElementById('$KEY_USENET_HOST').value.trim();
      var primaryPortRaw = document.getElementById('$KEY_USENET_PORT').value.trim();
      var primaryPort = parseOptionalInteger(
        primaryPortRaw,
        $MIN_PORT,
        $MAX_PORT,
        '$KEY_USENET_PORT',
        'Port must be a whole number from $MIN_PORT to $MAX_PORT.',
        primaryResultElement
      );
      if (primaryPort === false) return;
      var primaryTls = document.getElementById('$KEY_USENET_TLS').checked;
      var primaryUsername = document.getElementById('$KEY_USENET_USER').value;
      var primaryPasswordInput = document.getElementById('$KEY_USENET_PASS');
      var primaryPassword = primaryPasswordInput ? primaryPasswordInput.value : '';
      var primaryClearCheckbox = document.getElementById('${KEY_USENET_PASS.clearKey()}');
      var primaryCleared = Boolean(primaryClearCheckbox && primaryClearCheckbox.checked);
      var primaryHasSaved = primaryPasswordInput && primaryPasswordInput.dataset.hasSaved === '$FLAG_TRUE';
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
          savedKind: useSavedPrimary ? '${SettingsHtml.Doc.TEST_KIND_PRIMARY_USENET}' : null,
          savedSlot: null
        }
      );
      return;
    }

    var testUsenetBlockButton = target.closest('[${SettingsHtml.Attr.DATA_TEST_BLOCK}]');
    if (testUsenetBlockButton) {
      renumberBlocks();
      var testBlockCard = testUsenetBlockButton.closest('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]');
      var blockResultElement = testBlockCard.querySelector('[${SettingsHtml.Attr.DATA_TEST_RESULT}]');
      var blockHost = testBlockCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_HOST"]').value.trim();
      var blockPortInput = testBlockCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_PORT"]');
      var blockPortRaw = blockPortInput ? blockPortInput.value.trim() : '';
      var blockPort = parseOptionalInteger(
        blockPortRaw,
        $MIN_PORT,
        $MAX_PORT,
        blockPortInput ? blockPortInput.id : '',
        'Port must be a whole number from $MIN_PORT to $MAX_PORT.',
        blockResultElement
      );
      if (blockPort === false) return;
      var blockTls = testBlockCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_TLS"]').checked;
      var blockUsername = testBlockCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_USER"]').value;
      var blockPasswordInput = testBlockCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_PASS"]');
      var blockPassword = blockPasswordInput ? blockPasswordInput.value : '';
      var clearPassSel = '[${SettingsHtml.Attr.DATA_PART}="$PART_CLEAR_PASS"]';
      var blockClearCheckbox = testBlockCard.querySelector(clearPassSel);
      var blockCleared = Boolean(blockClearCheckbox && blockClearCheckbox.checked);
      var blockHasSaved = testBlockCard.dataset.savedHasPass === '$FLAG_TRUE';
      var blockSourceSel = '[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_SOURCE_SLOT"]';
      var blockSourceRaw = testBlockCard.querySelector(blockSourceSel).value.trim();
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
          savedKind: blockSavedSlot !== null ? '${SettingsHtml.Doc.TEST_KIND_BLOCK_USENET}' : null,
          savedSlot: blockSavedSlot
        }
      );
    }
  });

  function runTest(button, resultElement, endpoint, payload) {
    if (!resultElement) return;
    button.disabled = true;
    resultElement.hidden = false;
    resultElement.className = '${SettingsHtml.Css.TEST_RESULT_LOADING}';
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
        resultElement.className = data.ok
          ? '${SettingsHtml.Css.TEST_RESULT_OK}'
          : '${SettingsHtml.Css.TEST_RESULT_FAIL}';
        resultElement.textContent = (data.message || 'Done.') + suffix;
      })
      .catch(function () {
        resultElement.className = '${SettingsHtml.Css.TEST_RESULT_FAIL}';
        resultElement.textContent = 'Request failed. Check server connection.';
      })
      .then(function () {
        button.disabled = false;
      });
  }

  form.addEventListener('change', function (event) {
    var target = event.target;
    if (target.id === '$KEY_USENET_TLS' || target.dataset.part === '$SUFFIX_TLS') {
      target.dataset.tlsManual = '$FLAG_TRUE';
      return;
    }
    var indexerCardSel = '[${SettingsHtml.Attr.DATA_INDEXER_CARD}]';
    if (target.dataset.part === '$SUFFIX_ENABLED' && indexerList && target.closest(indexerCardSel)) {
      var enabledSel = indexerCardSel + ' [${SettingsHtml.Attr.DATA_PART}="$SUFFIX_ENABLED"]';
      var anyEnabled = Array.prototype.slice.call(
        indexerList.querySelectorAll(enabledSel)
      ).some(function (checkbox) { return checkbox.checked; });
      if (anyEnabled) {
        clearFieldError(INDEXERS_ERROR_FIELD);
        refreshSectionBadges();
      }
      return;
    }
    if (target.type !== 'checkbox' || !target.dataset.clearTarget || !target.checked) return;
    var group = target.closest('.${SettingsHtml.Css.FIELD_GROUP}');
    var secretInput = (group && group.querySelector('input[type="password"]')) ||
      document.getElementById(target.dataset.clearTarget);
    if (secretInput) secretInput.value = '';
  });

  form.addEventListener('input', function (event) {
    var target = event.target;
    if (target.id === '$KEY_USENET_PORT') {
      var primaryTlsCheckbox = document.getElementById('$KEY_USENET_TLS');
      if (primaryTlsCheckbox && primaryTlsCheckbox.dataset.tlsManual !== '$FLAG_TRUE') {
        primaryTlsCheckbox.checked = target.value.trim() !== '$PLAIN_NNTP_PORT';
      }
    } else if (target.dataset.part === '$SUFFIX_PORT') {
      var portBlockCard = target.closest('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]');
      var blockTlsCheckbox = portBlockCard
        ? portBlockCard.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_TLS"]')
        : null;
      if (blockTlsCheckbox && blockTlsCheckbox.dataset.tlsManual !== '$FLAG_TRUE') {
        blockTlsCheckbox.checked = target.value.trim() !== '$PLAIN_NNTP_PORT';
      }
    }

    var indexerCard = target.closest('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]');
    if (indexerCard && (target.dataset.part === '$SUFFIX_NAME' || target.dataset.part === '$SUFFIX_URL')) {
      var indexerCards = Array.prototype.slice.call(
        indexerList.querySelectorAll('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]')
      );
      updateIndexerCardTitle(indexerCard, indexerCards.indexOf(indexerCard) + 1);
    }

    var blockCard = target.closest('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]');
    if (blockCard && target.dataset.part === '$SUFFIX_HOST') {
      var blockCards = Array.prototype.slice.call(
        blockList.querySelectorAll('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]')
      );
      updateBlockCardTitle(blockCard, blockCards.indexOf(blockCard) + 1);
    }

    if (target.type === 'password' && target.value.length > 0) {
      var clearCheckbox = document.getElementById('$CLEAR_PREFIX' + target.id);
      var group = target.closest('.${SettingsHtml.Css.FIELD_GROUP}');
      if (!clearCheckbox && group) {
        clearCheckbox = group.querySelector('input[type="checkbox"][${SettingsHtml.Attr.DATA_CLEAR_TARGET}]');
      }
      if (clearCheckbox && clearCheckbox.checked) clearCheckbox.checked = false;
    }

    if (target.id) {
      clearFieldError(target.id);
      if (target.id === '$KEY_NZBCAST_PASSWORD') clearFieldError('$KEY_NZBCAST_PASSWORD_CONFIRM');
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
    var errorElement = form.querySelector('[${SettingsHtml.Attr.DATA_ERROR_FOR}="' + fieldName + '"]');
    if (!errorElement) return;
    errorElement.textContent = '';
    errorElement.hidden = true;
    var group = errorElement.closest('.${SettingsHtml.Css.FIELD_GROUP}') || errorElement.closest('label');
    if (group) group.classList.remove('${SettingsHtml.Css.FIELD_INVALID}');
  }

  function setFieldError(fieldName, message) {
    var errorElement = form.querySelector('[${SettingsHtml.Attr.DATA_ERROR_FOR}="' + fieldName + '"]');
    if (!errorElement) return;
    errorElement.textContent = message;
    errorElement.hidden = false;
    var group = errorElement.closest('.${SettingsHtml.Css.FIELD_GROUP}') || errorElement.closest('label');
    if (group) group.classList.add('${SettingsHtml.Css.FIELD_INVALID}');
  }

  function clearAllErrors() {
    form.querySelectorAll('[${SettingsHtml.Attr.DATA_ERROR_FOR}]').forEach(function (element) {
      element.textContent = '';
      element.hidden = true;
    });
    form.querySelectorAll('.${SettingsHtml.Css.FIELD_INVALID}').forEach(function (element) {
      element.classList.remove('${SettingsHtml.Css.FIELD_INVALID}');
    });
    var clientBanner = document.getElementById('${SettingsHtml.Id.CLIENT_ERROR_BANNER}');
    if (clientBanner) clientBanner.hidden = true;
    var serverBanner = document.getElementById('${SettingsHtml.Id.SERVER_ERROR_BANNER}');
    if (serverBanner) serverBanner.hidden = true;
  }

  function refreshSectionBadges() {
    validTabs.forEach(function (tabId) {
      var panel = document.querySelector('[${SettingsHtml.Attr.DATA_TAB_PANEL}="' + tabId + '"]');
      var badge = document.querySelector('[${SettingsHtml.Attr.DATA_TAB_BADGE}="' + tabId + '"]');
      if (!panel || !badge) return;
      var count = 0;
      panel.querySelectorAll('[${SettingsHtml.Attr.DATA_ERROR_FOR}]').forEach(function (element) {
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
      var apiKeyValue = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_API_KEY"]').value;
      if (hasLineBreak(apiKeyValue)) {
        addError(prefix + '$SUFFIX_API_KEY', SECTION_INDEXERS, 'API key must not contain line breaks.');
        return;
      }
      var clearCheckbox = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$PART_CLEAR_API_KEY"]');
      var cleared = Boolean(clearCheckbox && clearCheckbox.checked);
      var hasSaved = card.dataset.savedHasKey === '$FLAG_TRUE';
      var savedUrl = (card.dataset.savedUrl || '').trim();
      var sourceSlot = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_SOURCE_SLOT"]').value.trim();
      var hasTypedKey = !cleared && apiKeyValue.trim().length > 0;
      var hasRetainedKey = !cleared && apiKeyValue.trim().length === 0 &&
        hasSaved && sourceSlot.length > 0 && trimmedUrl === savedUrl;
      if (hasTypedKey || hasRetainedKey) return;
      var urlChanged = hasSaved && sourceSlot.length > 0 && savedUrl !== trimmedUrl;
      addError(
        prefix + '$SUFFIX_API_KEY',
        SECTION_INDEXERS,
        urlChanged ? 'Enter an API key for the new indexer URL.' : 'Indexer API key is required.'
      );
    }

    function validateIndexerCard(card, index) {
      var prefix = indexerPrefix(index + 1);
      var nameValue = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_NAME"]').value;
      var urlValue = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_URL"]').value;
      var timeoutValue = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_TIMEOUT"]').value;
      if (hasLineBreak(nameValue)) {
        addError(prefix + '$SUFFIX_NAME', SECTION_INDEXERS, 'Indexer name must not contain line breaks.');
      }
      validateIndexerUrl(urlValue, prefix + '$SUFFIX_URL');
      validateIndexerApiKey(card, prefix, urlValue.trim());
      validateIntegerRange(
        timeoutValue,
        prefix + '$SUFFIX_TIMEOUT',
        SECTION_INDEXERS,
        'Timeout',
        $MIN_INDEXER_TIMEOUT_SECONDS,
        $MAX_INDEXER_TIMEOUT_SECONDS,
        'Timeout must be between $MIN_INDEXER_TIMEOUT_SECONDS and $MAX_INDEXER_TIMEOUT_SECONDS seconds.'
      );
    }

    function validateBlockCard(card, index) {
      var prefix = blockPrefix(index + 1);
      var blockHost = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_HOST"]').value;
      var blockPort = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_PORT"]').value;
      var blockUsername = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_USER"]').value;
      var blockPassword = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_PASS"]').value;
      var blockConnections = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_CONNECTIONS"]').value;

      validateHostField(blockHost, prefix + '$SUFFIX_HOST', 'Block server host is required.');
      validateIntegerRange(blockPort, prefix + '$SUFFIX_PORT', SECTION_USENET, 'Port', $MIN_PORT, $MAX_PORT);
      if (hasLineBreak(blockUsername)) {
        addError(prefix + '$SUFFIX_USER', SECTION_USENET, 'Username must not contain line breaks.');
      }
      if (hasLineBreak(blockPassword)) {
        addError(prefix + '$SUFFIX_PASS', SECTION_USENET, 'Password must not contain line breaks.');
      }
      validateIntegerRange(
        blockConnections,
        prefix + '$SUFFIX_CONNECTIONS',
        SECTION_USENET,
        'Connections',
        $MIN_CONNECTIONS,
        $MAX_CONNECTIONS
      );
    }

    function validateHostnamesField(hostnamesValue) {
      if (hasLineBreak(hostnamesValue) || hasControlCharacters(hostnamesValue)) {
        addError('$KEY_NZBCAST_HOSTNAMES', SECTION_ACCESS, 'Hostnames must not contain control characters.');
        return;
      }
      if (!hostnamesValue.trim()) return;
      var tokens = hostnamesValue.split(/[,\s]+/).map(function (token) { return token.trim(); }).filter(Boolean);
      var badToken = tokens.find(function (token) { return !isValidHostOrIp(token); });
      if (badToken) {
        addError('$KEY_NZBCAST_HOSTNAMES', SECTION_ACCESS, 'Invalid hostname or IP address: ' + badToken + '.');
      }
    }

    var tmdbInput = document.getElementById('$KEY_TMDB_READ_TOKEN');
    var tmdbValue = tmdbInput ? tmdbInput.value : '';
    if (hasLineBreak(tmdbValue)) {
      addError('$KEY_TMDB_READ_TOKEN', SECTION_CATALOG, 'TMDB token must not contain line breaks.');
    } else if (!tmdbValue.trim() && (!tmdbInput || tmdbInput.dataset.hasSaved !== '$FLAG_TRUE')) {
      addError('$KEY_TMDB_READ_TOKEN', SECTION_CATALOG, 'TMDB read access token is required.');
    }
    var omdbInput = document.getElementById('$KEY_OMDB_API_KEY');
    if (omdbInput && hasLineBreak(omdbInput.value)) {
      addError('$KEY_OMDB_API_KEY', SECTION_CATALOG, 'OMDb API key must not contain line breaks.');
    }

    var indexerCards = Array.prototype.slice.call(
      indexerList.querySelectorAll('[${SettingsHtml.Attr.DATA_INDEXER_CARD}]')
    );
    if (indexerCards.length === 0) {
      addError(INDEXERS_ERROR_FIELD, SECTION_INDEXERS, 'At least one indexer is required.');
    } else if (!indexerCards.some(function (card) {
      var checkbox = card.querySelector('[${SettingsHtml.Attr.DATA_PART}="$SUFFIX_ENABLED"]');
      return checkbox && checkbox.checked;
    })) {
      addError(INDEXERS_ERROR_FIELD, SECTION_INDEXERS, 'At least one indexer must be enabled.');
    }
    indexerCards.forEach(validateIndexerCard);

    validateHostField(
      document.getElementById('$KEY_USENET_HOST').value,
      '$KEY_USENET_HOST',
      'Usenet host is required.'
    );
    validateIntegerRange(
      document.getElementById('$KEY_USENET_PORT').value,
      '$KEY_USENET_PORT',
      SECTION_USENET,
      'Port',
      $MIN_PORT,
      $MAX_PORT
    );
    if (hasLineBreak(document.getElementById('$KEY_USENET_USER').value)) {
      addError('$KEY_USENET_USER', SECTION_USENET, 'Username must not contain line breaks.');
    }
    if (hasLineBreak(document.getElementById('$KEY_USENET_PASS').value)) {
      addError('$KEY_USENET_PASS', SECTION_USENET, 'Password must not contain line breaks.');
    }
    validateIntegerRange(
      document.getElementById('$KEY_USENET_CONNECTIONS').value,
      '$KEY_USENET_CONNECTIONS',
      SECTION_USENET,
      'Connections',
      $MIN_CONNECTIONS,
      $MAX_CONNECTIONS
    );

    var blockCards = Array.prototype.slice.call(
      blockList.querySelectorAll('[${SettingsHtml.Attr.DATA_BLOCK_CARD}]')
    );
    blockCards.forEach(validateBlockCard);

    var passwordValue = document.getElementById('$KEY_NZBCAST_PASSWORD').value;
    var passwordConfirmValue = document.getElementById('$KEY_NZBCAST_PASSWORD_CONFIRM').value;
    if (hasLineBreak(passwordValue)) {
      addError('$KEY_NZBCAST_PASSWORD', SECTION_ACCESS, 'Password must not contain line breaks.');
    }
    if (hasLineBreak(passwordConfirmValue)) {
      addError('$KEY_NZBCAST_PASSWORD_CONFIRM', SECTION_ACCESS, 'Password confirmation must not contain line breaks.');
    }
    if ((passwordValue.trim().length > 0 || passwordConfirmValue.trim().length > 0) &&
        passwordValue.trim() !== passwordConfirmValue.trim()) {
      addError('$KEY_NZBCAST_PASSWORD_CONFIRM', SECTION_ACCESS, 'Passwords do not match.');
    }
    validateHostnamesField(document.getElementById('$KEY_NZBCAST_HOSTNAMES').value);

    errors.forEach(function (error) {
      setFieldError(error.field, error.message);
    });
    refreshSectionBadges();

    if (errors.length > 0) {
      var clientBanner = document.getElementById('${SettingsHtml.Id.CLIENT_ERROR_BANNER}');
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
    var buttons = Array.prototype.slice.call(document.querySelectorAll('[${SettingsHtml.Attr.DATA_HEALTH_CHECK}]'));
    buttons.forEach(function (button) {
      button.addEventListener('click', function () {
        var endpoint = button.dataset.healthCheck || '$ROUTE_HEALTH';
        var icon = button.querySelector('[${SettingsHtml.Attr.DATA_HEALTH_ICON}]');
        button.disabled = true;
        button.title = 'Checking health...';
        if (icon) {
          icon.className = '${SettingsHtml.Css.HEALTH_ICON_LOADING}';
          icon.innerHTML = '';
        }
        fetch(endpoint, { method: 'GET', cache: 'no-store' })
          .then(function (response) {
            return response.text().then(function (body) {
              var statusText = (body || '').trim();
              var healthy = response.ok && statusText.toLowerCase() === 'ok';
              if (icon) {
                icon.className = healthy
                  ? '${SettingsHtml.Css.HEALTH_ICON_OK}'
                  : '${SettingsHtml.Css.HEALTH_ICON_FAIL}';
                icon.innerHTML = healthy ? CHECK_SVG : CROSS_SVG;
              }
              button.title = healthy
                ? 'Server is healthy (ok)'
                : ('Server health: ' + (statusText || ('HTTP ' + response.status)));
            });
          })
          .catch(function () {
            if (icon) {
              icon.className = '${SettingsHtml.Css.HEALTH_ICON_FAIL}';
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
    var button = document.querySelector('[${SettingsHtml.Attr.DATA_RESET_FAILED}]');
    if (!button) return;
    button.addEventListener('click', function () {
      var endpoint = button.dataset.resetFailed || '$ROUTE_RESET_FAILED';
      var counts = document.getElementById('${SettingsHtml.Id.FAILED_COUNTS}');
      var status = document.getElementById('${SettingsHtml.Id.RESET_FAILED_STATUS}');
      button.disabled = true;
      if (status) {
        status.className = '${SettingsHtml.Css.TEST_RESULT}';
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
            status.className = '${SettingsHtml.Css.TEST_RESULT_OK}';
            status.textContent = 'Cleared.';
          }
        })
        .catch(function () {
          if (status) {
            status.className = '${SettingsHtml.Css.TEST_RESULT_FAIL}';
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
