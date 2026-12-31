package net.thevpc.ntexup.engine.eval;

import net.thevpc.ntexup.api.document.node.*;
import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.document.style.NTxStyleRule;
import net.thevpc.ntexup.api.engine.CompileNodeVisitor;
import net.thevpc.ntexup.api.engine.ImportDependencyResult;
import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxRepository;
import net.thevpc.ntexup.api.engine.NTxSlideMeta;
import net.thevpc.ntexup.api.engine.NTxThemeId;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.ntexup.api.eval.*;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.document.*;
import net.thevpc.ntexup.api.parser.NTxNodeParser;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.ntexup.engine.impl.NTxCompiledDocumentImpl;
import net.thevpc.ntexup.engine.impl.NTxEngineUtils;
import net.thevpc.ntexup.engine.log.SilentNTxLogger;
import net.thevpc.ntexup.engine.parser.NTxDocumentLoadingResultImpl;
import net.thevpc.ntexup.engine.document.DefaultNTxNode;
import net.thevpc.ntexup.engine.parser.ctrlnodes.*;
import net.thevpc.ntexup.engine.repo.NTxThemeResolver;
import net.thevpc.nuts.concurrent.NScoredCallable;
import net.thevpc.nuts.core.NRepositorySpec;
import net.thevpc.nuts.core.NWorkspace;
import net.thevpc.nuts.reflect.NScorable;
import net.thevpc.nuts.reflect.NScorableContext;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.mon.NChronometer;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.util.*;


import java.util.*;
import java.util.function.Consumer;

public class NTxCompiler {
    private final NTxEngine engine;

    public NTxCompiler(NTxEngine engine) {
        this.engine = engine;
    }

    public NTxDocumentLoadingResult compileDocument(NTxCompiledDocument compiledDocument) {
        NChronometer chronometer = NChronometer.of();
        NTxDocument documentCopy = compiledDocument.rawDocument().copy();
        NTxSource source = documentCopy.root().source();
        SilentNTxLogger slog = new SilentNTxLogger();
        try {
            engine.addLog(slog);
            NTxNode root = documentCopy.root();
            List<NTxNode> rootChildren = root.children();
            root.clearChildren();
            NTxResolutionContextImpl context = new NTxResolutionContextImpl(new NTxNode[]{root}, NElement.ofNull(), null, false, engine, documentCopy, null, null, null,
                    compiledDocument,null,
                    null, engine.itemParser());
            DispatchCompileNodeVisitor dv = new DispatchCompileNodeVisitor(new CompileNodeVisitor() {
                @Override
                public void visitNode(NTxNode node, NTxResolutionContext context) {

                }

                @Override
                public void visitRule(NTxStyleRule a, NTxResolutionContext context) {
                    root.addRule(a);
                }

                @Override
                public void visitDefinition(NTxNodeDef a, NTxResolutionContext context) {

                }

                @Override
                public void visitFunction(NTxFunction a, NTxResolutionContext context) {

                }

                @Override
                public void visitProperty(NTxProp a, NTxResolutionContext context) {

                }

                @Override
                public void visitVar(String varName, NTxVar nTxVar, NTxResolutionContext context) {

                }
            });


            try (FillDocumentCompileNodeVisitor visitor = new FillDocumentCompileNodeVisitor(root, engine)) {
                for (NTxNode rootChild : rootChildren) {
                    context.doWithChild(rootChild, cc -> {
                        compileNode(cc, visitor);
                    });
                }
            }
            return new NTxDocumentLoadingResultImpl(documentCopy, source, slog.getErrorCount() == 0);
        } finally {
            engine.removeLog(slog);
            engine.log().log(NMsg.ofC("compiled document in %s", chronometer));
        }
    }

    public void compileNode(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxItem item = context.node();
        if (item instanceof DefaultNTxNode) {
            DefaultNTxNode c = (DefaultNTxNode) item;
            if (c.compiling) {
                return;
            }
        }
        try {
            NAssert.requireNamedNonNull(context, "context");
            boolean wasInPage = context.inPage();
            if (item instanceof DefaultNTxNode) {
                DefaultNTxNode c = (DefaultNTxNode) item;
                if (c.compiling) {
                    return;
                }
                c.compiling = true;
            }
            if (item instanceof NTxNode) {
                NTxNode node = (NTxNode) item;
                if (NTxNodeType.PAGE.equals(node.type())) {
                    //update reference!
                    context.setInPage(true);
                }
                if (!wasInPage && context.inPage()) {
                    //exit compilation here, won't process children
                    // because we are compiling document and not yet pages
                    visitor.visitNode(node, context);
                    return;
                }
                if (node instanceof CtrNTxNodeUncompiled) {
                    NElement raw = node.getRaw();
                    NElement oldElement = context.element();
                    try {
                        context.setElement(raw);
                        engine.parseNode(raw, context, o -> {
                            if (o.isPresent()) {
                                NTxItem v = o.get();
                                if (v == node) {
                                    visitor.visitNode(node, context);
                                    return;
                                }
                                new DispatchCompileNodeVisitor(visitor).visitItem(v, context);
                            }
                        });
                    } finally {
                        context.setElement(oldElement);
                    }
                    return;
                }
                node.setTemplateDefinition(context.def());
                //temporarely set parent, it will be changed later!!
                NTxUtils.setNodeParent(node, context.parent());
                context.doWithSibling(node, null, cc -> {
                    switch (node.type()) {
                        case NTxNodeType.CTRL_IF: {
                            compileNodeTree_if(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_NAME: {
                            compileNodeTree_name(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_INCLUDE: {
                            compileNodeTree_include(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_IMPORT: {
                            compileNodeTree_import(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_THEME: {
                            compileNodeTree_theme(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_THEME_REPOSITORIES: {
                            compileNodeTree_themeRepositories(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_EXTENSION_REPOSITORIES: {
                            compileNodeTree_extensionRepositories(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_FOR: {
                            compileNodeTree_for(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_ASSIGN: {
                            compileNodeTree_assign(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_ASSIGN_DEFAULT: {
                            compileNodeTree_assignDefault(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_EXPR: {
                            compileNodeTree_expr(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_CALL: {
                            compileNodeTree_call(cc, visitor);
                            return;
                        }
                        case NTxNodeType.CTRL_DEFINE: {
                            compileNodeTree_define(cc, visitor);
                            return;
                        }
                        case NTxNodeType.FRAGMENT: {
                            //inlined same scope
                            compileNodeTree_fragment(cc, visitor);
                            return;
                        }
                        case NTxNodeType.BLOCK: {
                            //inlined but scoped
                            compileNodeTree_block(cc, visitor);
                            return;
                        }
                        case NTxNodeType.PAGE:
                        case NTxNodeType.PAGE_GROUP:
                        case NTxNodeType.GROUP: {
                            //new scope
                            compileNodeTree_container(cc, visitor);
                            return;
                        }
                    }
                    compileNodeTree_default(cc, visitor);
                });
            } else {
                new DispatchCompileNodeVisitor(visitor).visitItem(item, context);
            }
        } finally {
            if (item instanceof DefaultNTxNode) {
                DefaultNTxNode c = (DefaultNTxNode) item;
                if (c.compiling) {
                    c.compiling = false;
                }
            }
        }
    }

//    private void dispatchOrCompileVisit(NTxItem a, CompileNodeVisitor visitor, NTxResolutionContext context, boolean compile) {
//        if (a instanceof NTxItemList) {
//            for (NTxItem item : ((NTxItemList) a).getItems()) {
//                dispatchOrCompileVisit(item, visitor, context, compile);
//            }
//            return;
//        }
//        if (a instanceof NTxNodeDef) {
//            visitor.visitDefinition((NTxNodeDef) a, context);
//        } else if (a instanceof NTxNode) {
//            NTxNode n = (NTxNode) a;
//            switch (((NTxNode) a).type()) {
//                case NTxNodeType.FRAGMENT: {
//                    for (NTxNode child : ((NTxNode) a).children()) {
//                        dispatchOrCompileVisit(child, visitor, context, compile);
//                    }
//                    return;
//                }
//            }
//            if (compile) {
//                context.doWithSibling(n, cc -> {
//                    NTxNode nn = cc.node();
//                    NTxNodeParser p = compileNodeTree(cc,nn.type()).orNull();
//                    if (p != null) {
//                        p.compileNode(nn, context);
//                    }
//                });
//            }
//            visitor.visitNode(n, context);
//        } else if (a instanceof NTxStyleRule) {
//            visitor.visitRule((NTxStyleRule) a, context);
//        } else if (a instanceof NTxFunction) {
//            visitor.visitFunction((NTxFunction) a, context);
//        } else if (a instanceof NTxProp) {
//            visitor.visitProperty((NTxProp) a, context);
//        } else {
//            throw new NIllegalArgumentException(NMsg.ofC("unexpected"));
//        }
//    }

//    private void dispatchVisit(NTxItem a, CompileNodeVisitor visitor, NTxResolutionContext context) {
//        if (a instanceof NTxItemList) {
//            for (NTxItem child : ((NTxItemList) a).getItems()) {
//                dispatchVisit(child, visitor, context);
//            }
//        } else if (a instanceof NTxNodeDef) {
//            visitor.visitDefinition((NTxNodeDef) a, context);
//        } else if (a instanceof NTxNode) {
//            if (NTxUtils.uid(((NTxNode) a).type()).equals(NTxNodeType.FRAGMENT)) {
//                for (NTxNode child : ((NTxNode) a).children()) {
//                    dispatchVisit(child, visitor, context);
//                }
//            } else {
//                visitor.visitNode((NTxNode) a, context);
//            }
//        } else if (a instanceof NTxStyleRule) {
//            visitor.visitRule((NTxStyleRule) a, context);
//        } else if (a instanceof NTxFunction) {
//            visitor.visitFunction((NTxFunction) a, context);
//        } else if (a instanceof NTxProp) {
//            visitor.visitProperty((NTxProp) a, context);
//        } else {
//            throw new NIllegalArgumentException(NMsg.ofC("unexpected"));
//        }
//    }

    private void compileNodeTree_container(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxNode node = context.node();
        List<NTxNode> children = node.children();
        node.clearChildren();
        for (NTxNode child : children) {
            context.doWithChild(child, ctx -> compileNode(ctx, new FillNodeCompileNodeVisitor(node)));
        }
        visitor.visitNode(node, context);
    }

    private void compileNodeTree_default(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxNode node = context.node();
        String nodeType = node.type();
        NTxNodeParser p = context.itemParser().nodeTypeParser(nodeType).orNull();
        if (p != null) {
            p.compileNode(node, context);
        } else {
            List<NTxNode> children = node.children();
            node.clearChildren();
            for (NTxNode child : children) {
                context.doWithChild(child, new Consumer<NTxResolutionContext>() {
                    @Override
                    public void accept(NTxResolutionContext ctx) {
                        compileNode(ctx, new FillNodeCompileNodeVisitor(node));
                    }
                });
            }
        }
        visitor.visitNode(node, context);
    }

    private void compileNodeTree_fragment(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxNode node = context.node();
        List<NTxNode> children = node.children();
        node.clearChildren();
        for (NTxNode child : children) {
            context.doWithChild(child, new Consumer<NTxResolutionContext>() {
                @Override
                public void accept(NTxResolutionContext ctx) {
                    compileNode(ctx, visitor);
                }
            });
        }
    }

    private void compileNodeTree_block(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxResolutionContext newContext = context.pushContext();
        NTxNode node = newContext.node();
        List<NTxNode> children = node.children();
        node.clearChildren();
        for (NTxNode child : children) {
            newContext.doWithChild(child, new Consumer<NTxResolutionContext>() {
                @Override
                public void accept(NTxResolutionContext ctx) {
                    compileNode(ctx, visitor);
                }
            });
        }
    }

    private void compileNodeTree_expr(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NElement varExpr = context.node().getProperty(NTxPropName.VALUE).get().getValue();
        NElement element = context.evalExpression(varExpr).get();
        engine.parseNode(element,
                context.withElement(element), a -> {
                    context.parent().mergeNode(a.get());
                }
        );
    }

    private void compileNodeTree_assign(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxNode node = context.node();
        String varName = node.getProperty(NTxPropName.NAME).get().getValue().asStringValue().get();
        NElement varExpr = node.getProperty(NTxPropName.VALUE).get().getValue();
        NElement evaluatedExpr = context.evalExpression(varExpr).orNull();
        context.setVar(varName, NTxVar.ofEvaluatedExpression(evaluatedExpr));
        // The screen renderer has no resolution context to read this one from
        if (NTxCompiledDocument.VAR_SHOW_RUNNING_TASKS.equals(varName) && context.compiledDocument() != null) {
            context.compiledDocument().setGlobalObject(varName, net.thevpc.ntexup.api.eval.NTxObjs.elem(evaluatedExpr));
        }
        visitor.visitNode(node, context);
    }

    private void compileNodeTree_assignDefault(NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxNode node = context.node();
        String varName = node.getProperty(NTxPropName.NAME).get().getValue().asStringValue().get();
        NElement varExpr = node.getProperty(NTxPropName.VALUE).get().getValue();
        NElement evaluatedExpr = context.evalExpression(varExpr).orNull();
        NTxVar v = context.getVar(varName).orNull();
        if (v == null) {
            context.setVar(varName, NTxVar.ofEvaluatedExpression(evaluatedExpr));
            visitor.visitNode(node, context);
        }
    }

    private void compileNodeTree_name(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeName node = (CtrlNTxNodeName) context.node();
        NElement c = node.getVarName();
        String name = c.asStringValue().get();
        NOptional<NTxVar> v = context.getVar(name);
        if (v.isPresent()) {
            NTxVar nTxVar = v.get();
            NElement e0 = nTxVar.get();
            List<NElement> all = new ArrayList<>();
            if (e0.isArray()) {
                all.addAll(e0.asArray().get().children());
            } else {
                all.add(e0);
            }
            for (NElement e : all) {
                engine.parseNode(e, context, n -> {
                    if (!n.isPresent()) {
                        context.log(NMsg.ofC("variable '%s' as '%s' could not be evaluated as a valid node", name, e).asWarning(), NTxUtils.sourceOf(node));
                    } else {
                        new DispatchCompileNodeVisitor(visitor).visitItem(n.get(), context);
                    }
                });
            }
        } else if (NTxUtils.isComponentSlot(name)) {
            //new DispatchCompileNodeVisitor(visitor).visitItem(node,context);
            visitor.visitNode(node, context);
        } else {
            NTxNodeParser p = context.itemParser().nodeTypeParser(name).orNull();
            if (p != null) {
                context.log(NMsg.ofC("variable '%s' not found, rendering as plain text.  If you meant a component, use '%s()' syntax", name, name).asWarning(), NTxUtils.sourceOf(node));
            } else {
                context.log(NMsg.ofC("variable '%s' not found, rendering as plain text", name).asWarning(), NTxUtils.sourceOf(node));
            }
            DefaultNTxNode t = DefaultNTxNode.ofText(name);
            t.setSource(node.source());
            visitor.visitNode(t, context);
        }
    }

    /**
     * call sites of the component calls being expanded on this thread (outermost first).
     * Nested calls inherit the outermost one so that a page produced deep inside theme
     * components (agenda-slide -> ... -> page) is attributed to the user file that made
     * the call, not to the theme file that defines the page.
     */
    private static final ThreadLocal<java.util.ArrayDeque<Object>> CALL_SOURCES = ThreadLocal.withInitial(java.util.ArrayDeque::new);

    private void _process_call_node(NTxNodeDef d, CtrlNTxNodeCall c, final NTxResolutionContext context, CompileNodeVisitor visitor) {
        java.util.ArrayDeque<Object> callSources = CALL_SOURCES.get();
        Object callSource = c.getUserObject("callSource").orNull();
        if (callSource == null) {
            callSource = callSources.peekLast();
        }
        if (callSource == null) {
            callSource = c.source();
        }
        boolean pushed = callSource != null;
        if (pushed) {
            callSources.addLast(callSource);
        }
        try {
            _process_call_node0(d, c, context, visitor, callSource);
        } finally {
            if (pushed) {
                callSources.removeLast();
            }
        }
    }

    private void _process_call_node0(NTxNodeDef d, CtrlNTxNodeCall c, final NTxResolutionContext context, CompileNodeVisitor visitor, Object callSource) {
        NTxNodeDefParam[] expectedParams = d.params();
        //first unset any parent COMPONENT_BODY_VAR_NAME and create a new context!
        DefaultNTxNode block = DefaultNTxNode.ofBlock();
        block.setParent(d);
        // assignments are evaluated eagerly, in order, inside the callee scope. The
        // call arguments therefore go first: an argument such as
        // title: either("${title}", "Note") must read the caller's 'title', not the
        // callee's own default for a parameter of the same name. Defaults come after,
        // only for the parameters the call left out, then the slot.
        List<NTxNode> assigns = new ArrayList<>();
        List<NTxNode> defaultAssigns = new ArrayList<>();
        List<String> defaultNames = new ArrayList<>();
        for (NTxNodeDefParam expectedParam : expectedParams) {
            if (expectedParam.value() != null) {
                defaultAssigns.add(DefaultNTxNode.ofAssign(expectedParam.name(), expectedParam.value(), context.source()));
                defaultNames.add(expectedParam.name());
            }
        }
        List<NElement> callBody = c.getCallBody();
        String[] defaultBody = d.defaultBody();
        if (defaultBody.length > 0 && !callBody.isEmpty()) {
            boolean forwardsSlot = callBody.size() == 1
                    && callBody.get(0).isName()
                    && NTxUtils.COMPONENT_SLOT_VAR_NAME.equals(callBody.get(0).asStringValue().orNull());
            if (!forwardsSlot) {
                NOptional<NElement> callerSlot = context.getVarValue(NTxUtils.COMPONENT_SLOT_VAR_NAME);
                List<NElement> resolvedBody = new ArrayList<>();
                for (NElement child : callBody) {
                    if (child.isName()
                            && NTxUtils.COMPONENT_SLOT_VAR_NAME.equals(child.asStringValue().orNull())) {
                        if (callerSlot.isPresent()) {
                            NElement value = callerSlot.get();
                            if (value.isArray()) {
                                resolvedBody.addAll(value.asArray().get().children());
                            } else {
                                resolvedBody.add(value);
                            }
                        }
                    } else {
                        resolvedBody.add(child);
                    }
                }
                callBody = resolvedBody;
            }
            Set<String> defaultBodyNames = new HashSet<>(Arrays.asList(defaultBody));
            boolean hasExplicitBody = false;
            for (NElement child : callBody) {
                String name;
                if (child.isNamedPair()) {
                    name = child.asPair().get().key().asStringValue().orNull();
                } else if (child.isNamed()) {
                    name = child.asNamed().get().name().orNull();
                } else {
                    continue;
                }
                if (name != null && defaultBodyNames.contains(NTxUtils.uid(name))) {
                    hasExplicitBody = true;
                    break;
                }
            }
            if (!hasExplicitBody && !forwardsSlot && !callBody.isEmpty()) {
                NElement wrappedCallBody = NElement.ofObjectBuilder(defaultBody[0])
                        .addAll(callBody)
                        .build();
                callBody = Collections.singletonList(NTxUtils.addCompilerDeclarationPath(wrappedCallBody, c.source()));
            }
        }
        NTxNode slotAssign = DefaultNTxNode.ofAssign(NTxUtils.COMPONENT_SLOT_VAR_NAME, NElement.ofArray(callBody.toArray(new NElement[0])), context.source());

        List<NElement> callArgs = c.getCallArgs();

        // remember the slide-level arguments (title/subtitle/chapter) so tools
        // (search, go-to-slide, HUD) can tell a slide title from the document
        // title/author rendered by the theme header
        Map<String, String> slideMeta = new LinkedHashMap<>();
        int callDepth = CALL_SOURCES.get().size();

        int posIndex = 0;
        java.util.Set<String> assignedNames = new java.util.HashSet<>();
        java.util.Set<String> paramNames = new java.util.HashSet<>();
        for (NTxNodeDefParam expectedParam : expectedParams) {
            paramNames.add(expectedParam.name());
        }
        for (NElement e : callArgs) {
            if (e.isNamedPair()) {
                NPairElement p = e.asPair().get();
                String n = p.key().asStringValue().get();
                captureSlideMeta(context, slideMeta, n, p.value());
                assigns.add(DefaultNTxNode.ofAssign(n, NTxUtils.addCompilerDeclarationPath(callSiteValue(context, p.value(), paramNames), c.source()), context.source()));
                assignedNames.add(n);
            } else {
                while (posIndex < expectedParams.length && assignedNames.contains(expectedParams[posIndex].name())) {
                    posIndex++;
                }
                if (posIndex < expectedParams.length) {
                    String paramName = expectedParams[posIndex].name();
                    assigns.add(DefaultNTxNode.ofAssign(paramName, NTxUtils.addCompilerDeclarationPath(callSiteValue(context, e, paramNames), c.source()), context.source()));
                    assignedNames.add(paramName);
                    posIndex++;
                }
            }
        }
        for (int i = 0; i < defaultAssigns.size(); i++) {
            if (!assignedNames.contains(defaultNames.get(i))) {
                assigns.add(defaultAssigns.get(i));
            }
        }
        // a declared parameter without default that the call left out is bound to ""
        // so that either("${p}", fallback) falls back instead of leaking "${p}"
        for (NTxNodeDefParam expectedParam : expectedParams) {
            if (expectedParam.value() == null && !assignedNames.contains(expectedParam.name())) {
                assigns.add(DefaultNTxNode.ofAssign(expectedParam.name(), NElement.ofString(""), context.source()));
            }
        }
        assigns.add(slotAssign);
        NTxNode[] oldBody = d.body();
        // component parameters / slot are fixed for the compiled page: their
        // render-time assignment must never invalidate the page graph
        for (int i = 0; i < assigns.size(); i++) {
            assigns.set(i, NTxAssign.markStatic(assigns.get(i)));
        }
        NTxResolutionContext newContext = context.pushContext();
        newContext.doWithChild(block, d, cc -> {
            FillNodeCompileNodeVisitor fill = new FillNodeCompileNodeVisitor(block);
            for (NTxNode assign : assigns) {
                cc.doWithChild(assign, new Consumer<NTxResolutionContext>() {
                    @Override
                    public void accept(NTxResolutionContext nTxResolutionContext) {
                        compileNode(cc, fill);
                    }
                });
            }
            for (int i = 0; i < oldBody.length; i++) {
                cc.doWithChild(reentrantCopy(oldBody[i]), new Consumer<NTxResolutionContext>() {
                    @Override
                    public void accept(NTxResolutionContext nTxResolutionContext) {
                        compileNode(cc, fill);
                    }
                });
            }
        });
        if (callSource != null) {
            block.setUserObject("callSource", callSource);
            for (NTxNode child : block.children()) {
                if (!child.getUserObject("callSource").isPresent()) {
                    child.setUserObject("callSource", callSource);
                }
            }
        }
        if (!slideMeta.isEmpty()) {
            NTxSlideMeta.attach(block, slideMeta, callDepth);
        }
        visitor.visitNode(block, context);
    }

    /**
     * The body of a component is shared by all its calls, and a node being compiled is skipped when met again
     * (see {@link #compileNode}). A component that calls itself reaches its own body while it is still being
     * compiled, so that inner call gets a copy of the node, free of the mark.
     */
    private static NTxNode reentrantCopy(NTxNode node) {
        if (node instanceof DefaultNTxNode && ((DefaultNTxNode) node).compiling) {
            NTxNode copy = node.copy();
            if (copy instanceof DefaultNTxNode) {
                ((DefaultNTxNode) copy).compiling = false;
            }
            copy.setParent(node.parent());
            return copy;
        }
        return node;
    }

    /**
     * An argument of a component call. Arguments are bound to the callee's parameters and evaluated when used,
     * in the callee's scope, so an argument that names one of the callee's own parameters ({@code level - 1}
     * in a call to a component whose parameter is {@code level}) would read the parameter it is meant to give
     * a value to. Such an argument is evaluated here, at the call site, where the names still mean the
     * caller's values; this is what makes a component able to call itself with smaller arguments. Any other
     * argument stays an expression, evaluated where it is used, as before.
     */
    private static NElement callSiteValue(NTxResolutionContext context, NElement argument, java.util.Set<String> calleeParams) {
        if (argument == null || calleeParams.isEmpty() || !mentionsAny(argument.toString(), calleeParams)) {
            return argument;
        }
        NElement value = context.evalExpression(argument).orNull();
        return value == null ? argument : value;
    }

    private static boolean mentionsAny(String expression, java.util.Set<String> names) {
        for (String name : names) {
            if (!name.isEmpty() && java.util.regex.Pattern.compile("(?<![\\w$.])" + java.util.regex.Pattern.quote(name) + "(?![\\w])").matcher(expression).find()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Collects the slide-level metadata arguments of a component call.
     * Only {@code title}/{@code subtitle}/{@code kicker}/{@code chapter}/
     * {@code section} are considered; the value must evaluate to a string.
     */
    private void captureSlideMeta(NTxResolutionContext context, Map<String, String> meta, String name, NElement value) {
        String key = slideMetaKey(name);
        if (key == null || meta.containsKey(key)) {
            return;
        }
        NElement evaluated = context.evalExpression(value).orNull();
        String s = evaluated == null ? null : evaluated.asStringValue().orNull();
        if (s != null && !s.trim().isEmpty()) {
            meta.put(key, s.trim());
        }
    }

    private static String slideMetaKey(String name) {
        if (name == null) {
            return null;
        }
        String n = NTxUtils.uid(name).replace("-", "").replace("_", "");
        switch (n) {
            case "title":
                return NTxSlideMeta.TITLE;
            case "subtitle":
                return NTxSlideMeta.SUBTITLE;
            case "kicker":
                return NTxSlideMeta.KICKER;
            case "chapter":
                return NTxSlideMeta.CHAPTER;
            case "section":
                return NTxSlideMeta.SECTION;
            default:
                return null;
        }
    }

    private void compileNodeTree_define(NTxResolutionContext context, CompileNodeVisitor visitor) {
        visitor.visitNode(context.node(), context);
        context.setNamedDef((NTxNodeDef) context.node());
    }

    private void compileNodeTree_call(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeCall c = (CtrlNTxNodeCall) context.node();
        String uid = c.getCallName();
        if (!context.inPage()) {
            NOptional<NTxNodeDef> dd = context.getNamedDef(uid);
            if (dd.isPresent()) {
                _process_call_node(dd.get(), c, context, visitor);
            } else {
                NOptional<NTxFunction> t = context.getFunction(uid);
                if (t.isPresent()) {
                    _process_call_fct(t.get(), c, context, visitor);
                    return;
                }
                visitor.visitNode(c, context);
            }
            return;
        }
        NTxNodeParser p = context.itemParser().nodeTypeParser(uid).orNull();
        if (p != null) {
            NScoredCallable<NTxItem> n = p.parseNode(
                    context.withElement(NElement.ofObjectBuilder()
                            .name(uid)
                            .addParams(c.getCallArgs())
                            .addAll(c.getCallBody())
                            .build())
            );
            NScorableContext scc = NScorableContext.of();
            if (NScorable.isValidScore(n, scc)) {
                NTxItem t = n.call();
                if (t != null) {
                    new DispatchCompileNodeVisitor(visitor).visitItem(t, context);
                }
                return;
            }
        }
        NOptional<NTxNodeDef> dd = context.getNamedDef(uid);
        if (dd.isPresent()) {
            _process_call_node(dd.get(), c, context, visitor);
        } else {
            NOptional<NTxFunction> t = context.getFunction(uid);
            if (t.isPresent()) {
                _process_call_fct(t.get(), c, context, visitor);
                return;
            }
            addErr(NMsg.ofC("undefined node %s", NMsg.ofStyledError(uid)), context, visitor);
        }
    }

    private void compileNodeTree_include(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeInclude node = (CtrlNTxNodeInclude) context.node();
        for (NElement callArg : node.getCallArgs()) {
            NElement r = context.evalExpression(NTxUtils.addCompilerDeclarationPath(callArg, NTxUtils.sourceOf(node))).orNull();
            NPath path = context.resolvePath(r);
            if (path == null) {
                context.log(NMsg.ofC("invalid include. path not found : %s", r).asWarning(), NTxUtils.sourceOf(node));
                continue;
            }
            if (path.isDirectory()) {
                path = path.resolve(NTxEngineUtils.NTEXUP_EXT_STAR_STAR);
            } else {
                ((NTxCompiledDocumentImpl) context.compiledDocument()).addMonitoredSource(path);
            }
            compileIncludePath(context, visitor, path, r);
        }
    }

    private void compileIncludePath(NTxResolutionContext context, CompileNodeVisitor visitor, NPath path, NElement original) {
        List<NPath> list = path.walkGlob().toList();
        list.sort(NTxEngineUtils::comparePaths);
        if (!list.isEmpty()) {
            for (NPath nPath : list) {
                if (nPath.isRegularFile()) {
                    NOptional<NTxItem> se = engine.loadNode(context.node(), nPath, context.compiledDocument());
                    if (se.isPresent()) {
                        NTxItem item = se.get();
                        NTxUtils.setNodeParent(item, context.parent());
                        ((NTxCompiledDocumentImpl) context.compiledDocument()).addMonitoredSource(nPath);
                        new DispatchCompileNodeVisitor(visitor).visitItem(item, context);
                    } else if (se.isError()) {
                        context.log(NMsg.ofC("invalid include. error loading : %s", nPath).asSevere(), NTxUtils.sourceOf(context.node()));
                    } else {
                        //just ignore...
                    }
                } else {
                    context.log(NMsg.ofC("invalid include. file not found : %s", nPath).asWarning(), NTxUtils.sourceOf(context.node()));
                }
            }
        } else {
            context.log(NMsg.ofC("invalid include. path not found : %s (as %s)", path, original).asWarning(), NTxUtils.sourceOf(context.node()));
        }
    }

    private void compileNodeTree_themeRepositories(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeThemeRepositories node = (CtrlNTxNodeThemeRepositories) context.node();
        if (context.inPage()) {
            context.log(NMsg.ofC("theme-repositories declaration must appear before pages").asError(), NTxUtils.sourceOf(node));
            return;
        }
        List<NTxRepository> repositories = parseRepositories(context, node.getCallArgs(), node, false);
        NTxCompiledDocumentImpl doc = (NTxCompiledDocumentImpl) context.compiledDocument();
        doc.setRepositories(repositories, context.source());
    }

    private void compileNodeTree_extensionRepositories(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeExtensionRepositories node = (CtrlNTxNodeExtensionRepositories) context.node();
        if (context.inPage()) {
            context.log(NMsg.ofC("extension-repositories declaration must appear before pages").asError(), NTxUtils.sourceOf(node));
            return;
        }
        List<NTxRepository> repositories = parseRepositories(context, node.getCallArgs(), node, true);
        NTxCompiledDocumentImpl doc = (NTxCompiledDocumentImpl) context.compiledDocument();
        doc.setExtensionRepositories(repositories, context.source());
        NPath baseDir = doc.source() == null ? null : doc.source().path().orNull();
        if (baseDir != null && baseDir.isRegularFile()) {
            baseDir = baseDir.parent();
        }
        for (NTxRepository repository : repositories) {
            if (repository.isDefault()) {
                continue;
            }
            if (NWorkspace.of().findRepositoryByName(repository.name()).isPresent()) {
                continue;
            }
            try {
                String location = repository.location();
                if (location.equals("~") || location.startsWith("~/") || location.startsWith("~\\")) {
                    location = NPath.ofUserHome()
                            .resolve(location.length() <= 1 ? "" : location.substring(2))
                            .toString();
                } else if (!NTxGitHelper.isGithubFolder(location)
                        && !location.contains("://")) {
                    NPath lp = NPath.of(location);
                    if (!lp.isAbsolute() && baseDir != null) {
                        location = baseDir.resolve(location).toString();
                    }
                }
                NWorkspace.of().addRepository(new NRepositorySpec()
                        .name(repository.name())
                        .location(location)
                        .create(true)
                        .enabled(true)
                        .failSafe(true));
            } catch (RuntimeException ex) {
                context.log(NMsg.ofC("unable to add extension repository '%s' (%s) : %s",
                        repository.name(), repository.location(), ex.getMessage()).asWarning(), NTxUtils.sourceOf(node));
            }
        }
    }

    private List<NTxRepository> parseRepositories(NTxResolutionContext context, List<NElement> args, NTxNode node,
                                                  boolean allowNamed) {
        List<NTxRepository> repositories = new ArrayList<>();
        int index = 0;
        for (NElement arg : args) {
            index++;
            if (arg.isNamedPair()) {
                NPairElement pair = arg.asNamedPair().get();
                String alias = pair.key().asStringValue().orNull();
                String location = evaluateText(context, pair.value());
                if (!allowNamed) {
                    // theme repository names come from the location itself
                    context.log(NMsg.ofC("theme repository alias '%s' is ignored; the name is derived from '%s'",
                            alias, location).asWarning(), NTxUtils.sourceOf(node));
                    if (NBlankable.isBlank(location)) {
                        context.log(NMsg.ofC("invalid repository entry %s", arg).asWarning(), NTxUtils.sourceOf(node));
                        continue;
                    }
                    try {
                        repositories.add(NTxRepository.parse(location, index));
                    } catch (RuntimeException ex) {
                        context.log(NMsg.ofC("invalid repository '%s' : %s", location, ex.getMessage()).asWarning(), NTxUtils.sourceOf(node));
                    }
                } else if (NBlankable.isBlank(location) && NTxRepository.DEFAULT_NAME.equalsIgnoreCase(alias)) {
                    repositories.add(NTxRepository.defaultRepository());
                } else {
                    try {
                        repositories.add(new NTxRepository(alias, location));
                    } catch (RuntimeException ex) {
                        context.log(NMsg.ofC("invalid repository '%s' : %s", arg, ex.getMessage()).asWarning(), NTxUtils.sourceOf(node));
                    }
                }
            } else {
                String value = evaluateText(context, arg);
                if (NBlankable.isBlank(value)) {
                    context.log(NMsg.ofC("invalid repository entry %s", arg).asWarning(), NTxUtils.sourceOf(node));
                    continue;
                }
                try {
                    repositories.add(NTxRepository.parse(value, index));
                } catch (RuntimeException ex) {
                    context.log(NMsg.ofC("invalid repository '%s' : %s", value, ex.getMessage()).asWarning(), NTxUtils.sourceOf(node));
                }
            }
        }
        return repositories;
    }

    private static class ParsedTheme {
        private final NTxThemeId id;
        private final String declared;

        private ParsedTheme(NTxThemeId id, String declared) {
            this.id = id;
            this.declared = declared;
        }
    }

    private void compileNodeTree_theme(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeTheme node = (CtrlNTxNodeTheme) context.node();
        if (context.inPage()) {
            context.log(NMsg.ofC("theme declaration must appear before pages").asError(), NTxUtils.sourceOf(node));
            return;
        }
        ParsedTheme parsed = parseThemeId(context, node);
        if (parsed == null) {
            return;
        }
        NTxThemeId id = parsed.id;
        NTxCompiledDocumentImpl doc = (NTxCompiledDocumentImpl) context.compiledDocument();
        NPath docRoot = doc.source() == null ? null : doc.source().path().orNull();
        NPath baseDir = docRoot;
        if (baseDir != null && baseDir.isRegularFile()) {
            baseDir = baseDir.parent();
        }
        NTxThemeResolver resolver = new NTxThemeResolver(doc.getRepositories(), baseDir, context.log());
        NTxThemeResolver.Resolution resolution = resolver.resolve(id);
        if (resolution == null) {
            return;
        }
        NPath themePath = resolution.path();
        doc.addThemeUse(new NTxCompiledDocumentImpl.ThemeUse(
                context.source(),
                parsed.declared,
                id,
                resolution.repository().name(),
                resolution.repository().location(),
                themePath
        ));
        compileIncludePath(context, visitor, themePath.resolve(NTxEngineUtils.NTEXUP_EXT_STAR_STAR), NElement.ofString(themePath.toString()));
    }

    private ParsedTheme parseThemeId(NTxResolutionContext context, CtrlNTxNodeTheme node) {
        List<NElement> args = node.getCallArgs();
        if (args.isEmpty()) {
            context.log(NMsg.ofC("theme requires a name, layout and version").asError(), NTxUtils.sourceOf(node));
            return null;
        }
        if (args.size() == 1 && !args.get(0).isNamedPair()) {
            String value = evaluateText(context, args.get(0));
            if (NBlankable.isBlank(value)) {
                context.log(NMsg.ofC("invalid theme declaration").asError(), NTxUtils.sourceOf(node));
                return null;
            }
            try {
                return new ParsedTheme(NTxThemeId.parse(value), value);
            } catch (RuntimeException ex) {
                context.log(NMsg.ofC("invalid theme id '%s' : %s", value, ex.getMessage()).asError(), NTxUtils.sourceOf(node));
                return null;
            }
        }
        String name = null;
        String layout = null;
        String version = null;
        String repository = null;
        List<String> positional = new ArrayList<>();
        for (NElement arg : args) {
            if (arg.isNamedPair()) {
                NPairElement pair = arg.asNamedPair().get();
                String key = NTxUtils.uid(pair.key().asStringValue().orNull());
                String value = evaluateText(context, pair.value());
                switch (key) {
                    case "name":
                    case "theme":
                        name = value;
                        break;
                    case "layout":
                        layout = value;
                        break;
                    case "version":
                        version = value;
                        break;
                    case "repository":
                    case "repo":
                        repository = value;
                        break;
                    default:
                        context.log(NMsg.ofC("unknown theme parameter '%s'", key).asWarning(), NTxUtils.sourceOf(node));
                }
            } else {
                positional.add(evaluateText(context, arg));
            }
        }
        if (name == null && !positional.isEmpty()) {
            name = positional.get(0);
        }
        if (layout == null && positional.size() > 1) {
            layout = positional.get(1);
        }
        if (version == null && positional.size() > 2) {
            version = positional.get(2);
        }
        try {
            if (name != null && (name.contains(":") || name.contains("#"))) {
                NTxThemeId parsed = NTxThemeId.parse(name);
                if (version != null) {
                    parsed = parsed.withVersion(version);
                }
                if (repository != null) {
                    parsed = parsed.withRepository(repository);
                }
                return new ParsedTheme(parsed, name);
            }
            NTxThemeId id = new NTxThemeId(repository, name, version);
            // the literal that normalization has to find in the source is the
            // name, not the reconstructed short id (named form may be split)
            return new ParsedTheme(id, id.name());
        } catch (RuntimeException ex) {
            context.log(NMsg.ofC("invalid theme declaration : %s", ex.getMessage()).asError(), NTxUtils.sourceOf(node));
            return null;
        }
    }

    private String evaluateText(NTxResolutionContext context, NElement element) {
        if (element == null) {
            return null;
        }
        NElement r = context.evalExpression(NTxUtils.addCompilerDeclarationPath(element, context.source())).orNull();
        if (r == null || r.isNull()) {
            return null;
        }
        return NTxValue.of(r).asStringOrName().orNull();
    }

    private void compileNodeTree_import(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeImport node = (CtrlNTxNodeImport) context.node();
        List<String> toImport = new ArrayList<>();
        for (NElement callArg : node.getCallArgs()) {
            NElement r = context.evalExpression(NTxUtils.addCompilerDeclarationPath(callArg, NTxUtils.sourceOf(node))).orNull();
            String s = NTxValue.of(r).asString().orNull();
            toImport.add(s);
        }
        //import is global
        // TODO : add some context to "accessible imports some how!!
        // dont now how (need track each class where is came from
        // does nuts support this ? it should, its a common use
        NTxCompiledDocumentImpl doc = (NTxCompiledDocumentImpl) context.compiledDocument();
        List<ImportDependencyResult> results = engine.importDependencies(toImport.toArray(new String[0])).all();
        for (ImportDependencyResult a : results) {
            doc.addDependencyFingerprintPart(a.getLoadedDependency());
        }
        if (toImport.size() == results.size()) {
            for (int i = 0; i < toImport.size(); i++) {
                String declared = toImport.get(i);
                if (NBlankable.isBlank(declared)) {
                    continue;
                }
                String resolved = declared;
                ImportDependencyResult r = results.get(i);
                if (r.getLoadedDependency() != null) {
                    resolved = r.getLoadedDependency().id().toString();
                } else if (r.getDependency() != null) {
                    resolved = r.getDependency().toId().toString();
                }
                doc.addImportUse(new NTxCompiledDocumentImpl.ImportUse(context.source(), declared, resolved));
            }
        }
    }

    private void compileNodeTree_if(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeIf node = (CtrlNTxNodeIf) context.node();
        NElement cond = node.getCond();
        NElement r = context.evalExpression(cond).orNull();
        boolean b = NTxUtils.asBoolean(r);
        if (b) {
            List<NTxNode> tb = node.getTrueBloc();
            if (tb != null) {
                for (NTxNode d : tb) {
                    d = d.copy();
                    d.setParent(context.parent());
                    new DispatchCompileNodeVisitor(visitor).visitItem(d, context);
                }
            }
        } else {
            List<NTxNode> tb = node.getFalseBloc();
            if (tb != null) {
                for (NTxNode d : tb) {
                    d = d.copy();
                    d.setParent(context.parent());
                    new DispatchCompileNodeVisitor(visitor).visitItem(d, context);
                }
            }
        }
    }

    private void compileNodeTree_for(NTxResolutionContext context, CompileNodeVisitor visitor) {
        CtrlNTxNodeFor node = (CtrlNTxNodeFor) context.node();
        NElement varName = node.getVarName();
        NElement varExpr = node.getVarExpr();
        String varNameStr = null;
        if (varName.isName()) {
            varNameStr = varName.asStringValue().get();
        } else {
            addErr(NMsg.ofC("expected varName in for construct : %s", node), context, visitor);
        }
        NElement anyVal = context.evalExpression(varExpr).orNull();
        List<NElement> b = new ArrayList<>();
        if (anyVal.isAnyArray()) {
            b.addAll(anyVal.asArray().get().children());
        } else {
            b.add(anyVal);
        }
        for (NElement o : b) {
            NTxResolutionContext icontext = context.withVar(varNameStr, NTxVar.ofEvaluatedExpression(o));
            for (NElement e : node.getBody()) {
                NTxResolutionContext itemContext = icontext.withElement(e);
                engine.parseNode(e,
                        itemContext, node2 -> {
                            NTxUtils.setNodeParent(node2.get(), context.parent());
                            new DispatchCompileNodeVisitor(new IterationVisitor(visitor)).visitItem(node2.get(), itemContext);
                        }
                );
            }
        }
    }

    /** User object of a node generated by a loop: the context of its iteration. */
    public static final String GENERATION_CONTEXT = "generationContext";

    /**
     * Hands every node of a loop iteration to the real visitor after noting the context it was produced in, so a
     * document-level loop that generates pages (or calls that generate pages) keeps the iteration's variables.
     */
    private static final class IterationVisitor implements CompileNodeVisitor {
        private final CompileNodeVisitor next;

        IterationVisitor(CompileNodeVisitor next) {
            this.next = next;
        }

        @Override
        public void visitNode(NTxNode node, NTxResolutionContext context) {
            if (context != null && !node.getUserObject(GENERATION_CONTEXT).isPresent()) {
                node.setUserObject(GENERATION_CONTEXT, context);
            }
            next.visitNode(node, context);
        }

        @Override
        public void visitRule(NTxStyleRule a, NTxResolutionContext context) {
            next.visitRule(a, context);
        }

        @Override
        public void visitDefinition(NTxNodeDef a, NTxResolutionContext context) {
            next.visitDefinition(a, context);
        }

        @Override
        public void visitFunction(NTxFunction a, NTxResolutionContext context) {
            next.visitFunction(a, context);
        }

        @Override
        public void visitProperty(NTxProp a, NTxResolutionContext context) {
            next.visitProperty(a, context);
        }

        @Override
        public void visitVar(String varName, NTxVar nTxVar, NTxResolutionContext context) {
            next.visitVar(varName, nTxVar, context);
        }
    }

    private void addErr(NMsg msg, NTxResolutionContext context, CompileNodeVisitor visitor) {
        engine.log().log(msg.asError());
        visitor.visitNode(new CtrlNTxNodeError(context.source(), msg), context);
    }

    private void _process_call_fct(NTxFunction t, CtrlNTxNodeCall c, NTxResolutionContext context, CompileNodeVisitor visitor) {
        NTxSource source = NTxUtils.sourceOf(c);
        NElement result = t.invoke(
                context.engine().createFunctionArgs(
                        t.name(),
                        c.getCallArgs().toArray(new NElement[0]),
                        context
                )
        );
        if (result == null) {
            visitor.visitNode(new CtrlNTxNodeSimpleResult(source, NElement.ofNull()), context);
            return;
        }
        engine.parseNode(result, context.withElement(result), n -> {
            if (n.isPresent()) {
                NTxItem nn = n.get();
                new DispatchCompileNodeVisitor(visitor).visitItem(nn, context);
            } else {
                addErr(NMsg.ofC("not found node for %s : %s", result.type().id(), NTxUtils.snippet(result)), context, visitor);
            }
        });
    }

}
