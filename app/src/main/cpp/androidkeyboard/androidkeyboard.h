/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
#ifndef FCITX5_ANDROID_ANDROIDKEYBOARD_H
#define FCITX5_ANDROID_ANDROIDKEYBOARD_H

#include <fcitx-config/iniparser.h>
#include <fcitx-utils/inputbuffer.h>
#include <fcitx-utils/i18n.h>
#include <fcitx/addonfactory.h>
#include <fcitx/addonmanager.h>
#include <fcitx/inputmethodengine.h>
#include <fcitx/action.h>
#include <chrono>
#include <filesystem>
#include <future>
#include <memory>
#include <optional>
#include <unordered_map>
#include <vector>

namespace fcitx {

class Instance;

enum class ChooseModifier {
    NoModifier, Alt, Control, Super
};

FCITX_CONFIG_ENUM_NAME_WITH_I18N(
        ChooseModifier,
        N_("None"), N_("Alt"), N_("Control"), N_("Super")
);

FCITX_CONFIGURATION(
        AndroidKeyboardEngineConfig,
        Option<bool>
            enableWordHint{this, "EnableWordHint", _("Enable word hint"), true};
        Option<bool>
            hintOnPhysicalKeyboard{this, "WordHintOnPhysicalKeyboard", _("Enable word hint when using physical keyboard"), false};
        Option<bool>
            editorControlledWordHint{this, "EditorControlledWordHint", _("Disable word hint based on editor attributes"), true};
        Option<bool>
            enableUserWordHint{this, "EnableUserWordHint", _("Enable custom English word list"), true};
        Option<int, IntConstrain>
            pageSize{this, "PageSize", _("Word hint page size"), 5, IntConstrain(3, 10)};
        Option<int, IntConstrain>
            phrasePredictionSize{this, "PhrasePredictionSize", _("Phrase prediction candidates per prefix"), 10, IntConstrain(1, 20)};
        OptionWithAnnotation<ChooseModifier, ChooseModifierI18NAnnotation>
            chooseModifier{this, "ChooseModifier", _("Choose key modifier"), ChooseModifier::Alt};
        Option<bool>
            insertSpace{this, "InsertSpace", _("Insert space between words"), false};
)

class AndroidKeyboardEngine;

struct AndroidKeyboardEngineState : public InputContextProperty {
    InputBuffer buffer_;
    std::string origKeyString_;
    bool prependSpace_ = false;
    std::vector<std::string> contextWords_;

    void reset() {
        buffer_.clear();
        origKeyString_.clear();
        prependSpace_ = false;
    }
};

class AndroidKeyboardEngine final : public InputMethodEngineV3 {
public:
    static int constexpr MaxBufferSize = 20;
    static int constexpr SpellCandidateSize = 20;

    explicit AndroidKeyboardEngine(Instance *instance);

    Instance *instance() { return instance_; }

    void keyEvent(const InputMethodEntry &entry, KeyEvent &event) override;

    std::vector<InputMethodEntry> listInputMethods() override;

    static const inline std::string ConfPath = "conf/androidkeyboard.conf";

    void reloadConfig() override;

    void save() override;

    const Configuration *getConfig() const override { return &config_; }

    void setConfig(const RawConfig &config) override;

    void activate(const InputMethodEntry &entry, InputContextEvent &event) override;

    void deactivate(const InputMethodEntry &entry, InputContextEvent &event) override;

    void reset(const InputMethodEntry &entry, InputContextEvent &event) override;

    void resetState(InputContext *inputContext, bool fromCandidate = false);

    void recordCommittedText(InputContext *inputContext, const std::string &text);

    FCITX_ADDON_DEPENDENCY_LOADER(spell, instance_->addonManager());
//    FCITX_ADDON_DEPENDENCY_LOADER(emoji, instance_->addonManager());
//    FCITX_ADDON_DEPENDENCY_LOADER(quickphrase, instance_->addonManager());

    void updateCandidate(const InputMethodEntry &entry, InputContext *inputContext);
    // Update preedit and send ui update.
    void updateUI(InputContext *inputContext);

    auto factory() { return &factory_; }

    // Return true if event is pushed to buffer.
    // Return false if event will be skipped by buffer, usually this means caller
    // need to call commit buffer and forward event manually.
    bool updateBuffer(InputContext *inputContext, const KeyEvent& event);

    // Commit current buffer, also reset the state.
    // See also preeditString().
    void commitBuffer(InputContext *inputContext);

    void invokeActionImpl(const InputMethodEntry &entry, InvokeActionEvent &event) override;

private:
    bool supportHint(const std::string &language);
    void reloadUserWordsIfNeeded(bool force = false);
    void reloadEmojiKeywordsIfNeeded();
    void learnPhrasePrediction(InputContext *inputContext, const std::vector<std::string> &words);
    void addPhrasePredictionToCache(const std::string &prefix, const std::string &next, int score);
    void flushLearnedPhrasePredictions(bool force = false);
    std::vector<std::pair<std::string, std::string>> userWordHints(const std::string &input);
    std::vector<std::pair<std::string, std::string>> customPhraseHints(const std::string &input);
    std::vector<std::pair<std::string, std::string>> phrasePredictionHints(InputContext *inputContext, const std::string &input);
    /**
     * preedit string and byte cursor
     */
    std::pair<std::string, size_t> preeditWithCursor(InputContext *inputContext);

    Instance *instance_;
    AndroidKeyboardEngineConfig config_;
    KeyList selectionKeys_;
    fcitx::SimpleAction wordHintAction_;
    struct UserWord {
        std::string word;
        std::string lower;
    };
    struct PhrasePrediction {
        std::string next;
        int score;
    };
    struct CustomPhrase {
        std::string key;
        int order;
        std::string phrase;
    };
    // Everything rebuilt from the data directory; produced on a worker thread.
    struct UserData {
        std::vector<UserWord> words;
        std::vector<CustomPhrase> phrases;
        std::unordered_map<std::string, std::vector<PhrasePrediction>> predictions;
        std::unordered_map<std::string, std::unordered_map<std::string, int>> learned;
        std::filesystem::file_time_type newest{};
    };
    static std::shared_ptr<UserData> loadUserData(
            std::filesystem::path base,
            std::vector<std::filesystem::path> systemPhraseFiles,
            std::filesystem::file_time_type newest);

    std::vector<UserWord> userWords_;
    std::optional<std::unordered_map<std::string, std::vector<std::string>>> englishEmojiKeywords_;
    std::vector<CustomPhrase> customPhrases_;
    std::unordered_map<std::string, std::vector<PhrasePrediction>> phrasePredictions_;
    std::unordered_map<std::string, std::unordered_map<std::string, int>> learnedPhrasePredictionScores_;
    bool learnedPhrasePredictionsDirty_ = false;
    std::chrono::steady_clock::time_point learnedPhrasePredictionsLastChanged_{};
    std::filesystem::file_time_type userWordsLastModified_{};
    std::chrono::steady_clock::time_point userDataLastChecked_{};
    std::chrono::steady_clock::time_point emojiKeywordsLastChecked_{};
    std::filesystem::file_time_type emojiKeywordsStamp_{};
    std::future<std::shared_ptr<UserData>> pendingUserData_;
    unsigned learnEpoch_ = 0;
    unsigned pendingLearnEpoch_ = 0;

    FactoryFor<AndroidKeyboardEngineState> factory_{
            [](InputContext &) { return new AndroidKeyboardEngineState; }
    };
};

class AndroidKeyboardEngineFactory : public AddonFactory {
public:
    AddonInstance *create(AddonManager *manager) override {
        return new AndroidKeyboardEngine(manager->instance());
    }
};

}

#endif //FCITX5_ANDROID_ANDROIDKEYBOARD_H
