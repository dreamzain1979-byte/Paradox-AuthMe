package net.paradox.auth;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import java.util.ArrayList;
import java.util.List;

/** The yellow warning icon beside the title is added by the vanilla client to server dialogs. */
final class LoginDialogManager {
    static final Key SUBMIT = Key.key("paradoxauth:submit");
    static final Key CANCEL = Key.key("paradoxauth:cancel");
    enum Kind { LOGIN, REGISTER, BACKUP }
    private final ParadoxAuth plugin;

    LoginDialogManager(ParadoxAuth plugin) { this.plugin = plugin; }

    Dialog build(Kind kind, Component error) {
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        var body = new ArrayList<DialogBody>();
        body.add(DialogBody.plainMessage(plugin.msg(k + "-prompt")));
        if (error != null) body.add(DialogBody.plainMessage(error));
        var inputs = new ArrayList<DialogInput>();
        inputs.add(DialogInput.text("password", plugin.msg("password")).maxLength(64).width(200).build());
        if (kind != Kind.LOGIN)
            inputs.add(DialogInput.text("confirm", plugin.msg("confirm")).maxLength(64).width(200).build());
        return Dialog.create(f -> f.empty()
                .base(DialogBase.builder(plugin.msg(k + "-title"))
                        .canCloseWithEscape(false)
                        .afterAction(DialogBase.DialogAfterAction.WAIT_FOR_RESPONSE)
                        .body(body).inputs(inputs).build())
                .type(DialogType.confirmation(
                        button(kind == Kind.LOGIN ? "login-button" : "register-button", SUBMIT),
                        button("cancel-button", CANCEL))));
    }

    private ActionButton button(String key, Key action) {
        return ActionButton.builder(plugin.msg(key)).width(150)
                .action(DialogAction.customClick(action, null)).build();
    }
}
