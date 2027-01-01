package com.intellij.plugins.haxe.runner.debugger.dap.ide;

import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.plugins.haxe.runner.debugger.HaxeDebuggerExpressions;
import com.intellij.plugins.haxe.runner.debugger.HaxeDebuggerSupportUtils;
import com.intellij.plugins.haxe.runner.debugger.dap.protocol.Response;
import com.intellij.plugins.haxe.runner.debugger.dap.protocol.Variable;
import com.intellij.plugins.haxe.runner.debugger.dap.protocol.requests.*;
import com.intellij.plugins.haxe.runner.debugger.dap.protocol.responses.*;
import com.intellij.psi.PsiElement;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.evaluation.ExpressionInfo;
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.concurrency.Promise;

/**
 * Watches/hover/Evaluate-dialog support: the expression goes to the server's
 * own interpreter, optionally rewritten first by the backend (e.g. bare class
 * names qualified against the frame file's imports).
 */
final class DapDebuggerEvaluator extends XDebuggerEvaluator {
  private static final Logger LOG = Logger.getInstance(DapDebuggerEvaluator.class);
  private static final Pattern INT_OR_STRING = Pattern.compile("-?\\d+|\".*\"", Pattern.DOTALL);

  private final DapDebugProcess process;
  private final int frameId;
  private final @Nullable XSourcePosition framePosition;

  DapDebuggerEvaluator(DapDebugProcess process, int frameId, @Nullable XSourcePosition framePosition) {
    this.process = process;
    this.frameId = frameId;
    this.framePosition = framePosition;
  }

  @Override
  public @NotNull Promise<ExpressionInfo> getExpressionInfoAtOffsetAsync(@NotNull Project project, @NotNull Document document,
                                                                         int offset, boolean sideEffectsAllowed) {
    return ReadAction.nonBlocking(() -> HaxeDebuggerExpressions.atOffset(project, document, offset, sideEffectsAllowed))
      .expireWhen(project::isDisposed)
      .submit(AppExecutorUtil.getAppExecutorService());
  }

  @Override
  public void evaluate(@NotNull String expression, @NotNull XEvaluationCallback callback,
                       @Nullable XSourcePosition expressionPosition) {
    process.onRequestThread(() -> {
      String qualified = process.backend().qualifyExpression(
        process.getSession().getProject(), framePosition, expression);

      Response response = process.sendRequest(EvaluateRequest.of(frameId, qualified, "watch"));
      if (response instanceof EvaluateResponse evaluated && response.isSuccess()) {
        Variable result = new Variable();
        result.setName(expression);
        result.setValue(withConstantName(expression, evaluated.getBody().getResult()));
        result.setType(evaluated.getBody().getType());
        result.setVariablesReference(evaluated.getBody().getVariablesReference());
        // a watch/hover result has no editable container (0); child expansion
        // still uses the result's own reference. Seed the path with the
        // evaluated EXPRESSION verbatim (it already parsed), so children get
        // "expr.field" paths and re-selecting the result prefills what was typed.
        callback.evaluated(new DapValue(process, result, 0,
                                          !expression.isBlank() ? expression : null));
        // rebuildViews() is deliberately NOT called here even when an assignment changed
        // debuggee state: the evaluate dialog already calls session.rebuildViews()
        // in its own evaluationDone(), and a second one from this (request) thread
        // races the platform's post-evaluation refresh and can double the
        // "result" node in the dialog.
      } else {
        String message = response != null && response.getMessage() != null
                         ? response.getMessage() : "Cannot evaluate";
        callback.errorOccurred(message);
      }
    }, () -> callback.errorOccurred("Debug session is shutting down"));
  }

  private @Nullable String withConstantName(String expression, @Nullable String value) {
    if (framePosition == null || value == null || !INT_OR_STRING.matcher(value).matches()) return value;
    Project project = process.getSession().getProject();
    try {
      String name = ReadAction.nonBlocking(() -> {
        if (DumbService.isDumb(project)) return null;
        PsiElement context = HaxeDebuggerSupportUtils.getContextElement(framePosition.getFile(), framePosition.getOffset(), project);
        return context != null ? HaxeDebuggerExpressions.constantName(project, context, expression, value) : null;
      }).executeSynchronously();
      return name != null ? value + " (" + name + ")" : value;
    }
    catch (RuntimeException e) {
      LOG.warn("Could not name the value of '" + expression + "'", e);
      return value;
    }
  }
}
