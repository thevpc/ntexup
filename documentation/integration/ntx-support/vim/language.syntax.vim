" ntexup.vim – Syntax highlighting for NTexUp

if exists("b:current_syntax")
  finish
endif

" identifiers may contain '-' (page-group, font-size, content-slide, ...)
syn iskeyword @,48-57,_,192-255,-

" NOTE: when several match/region items start at the same position, the one
" defined LAST wins, so generic items (symbols, numbers) come first and
" comments/strings come last.

" Symbols
syn match ntexupSymbol "[:(){}\[\];,+*/=<>!|&%]"
syn match ntexupSymbol ":="
" '-' is an operator only when not inside an identifier (draw-contour)
syn match ntexupSymbol "\v(\w)@<!-|-(\w)@!"

" Numbers (not inside identifiers like plot2d or Gray89), with optional unit (2%P)
syn match ntexupNumber "\v(\w|\.)@<!\d+(\.\d*)?([eE][+-]?\d+)?(\w)@!(\%\a*)?"
syn match ntexupNumber "\v(\w)@<!\.\d+([eE][+-]?\d+)?(\w)@!(\%\a*)?"

" Directives (@define ...)
syn match ntexupDirective "@\k\+"

" Variables ($name, ${expr})
syn match ntexupVariable "\$\h\w*"
syn region ntexupVariable matchgroup=ntexupVariable start="\${" end="}" contained oneline

" Keywords (category 1)
syn keyword ntexupKwd1 page page-group import include if else true false
syn keyword ntexupKwd1 styles template ntexup json xml yaml tson
syn keyword ntexupKwd1 arrayLeftRotate arrayRightRotate
syn keyword ntexupKwd1 body either eitherPath
syn keyword ntexupKwd1 rotateSinebowColor lighterColor darkerColor

" Keywords2 (drawing primitives)
syn keyword ntexupKwd2 arc circle ellipse line rectangle polygon polyline points
syn keyword ntexupKwd2 grid group flow gantt
syn keyword ntexupKwd2 sphere cylinder diamond hexagon pentagon octagon nonagon
syn keyword ntexupKwd2 trapezoid triangle triangle-full oval-full parallelogram
syn keyword ntexupKwd2 text txt image img plot2d

" Keywords3 (attributes)
syn keyword ntexupAttr at anchor position top bottom left right center
syn keyword ntexupAttr size width height columns rows
syn keyword ntexupAttr color bg fg stroke fill margin
syn keyword ntexupAttr font-bold font-italic font-size font-underline font-family
syn keyword ntexupAttr debug hide show start-arrow end-arrow

" Keywords4 (document-level metadata)
syn keyword ntexupDoc documentTitle documentSubtitle documentAuthor
syn keyword ntexupDoc documentSection documentSubsection
syn keyword ntexupDoc agenda-slide cover-slide content-slide thankyou-slide

" Strings ("""...""" must be defined after "..." to take precedence)
syn match  ntexupEscape "\\." contained
syn region ntexupString start=+"+ skip=+\\\\\|\\"+ end=+"+ contains=ntexupEscape,ntexupVariable
syn region ntexupString start=+'+ skip=+\\\\\|\\'+ end=+'+ contains=ntexupEscape
syn region ntexupString start=+"""+ end=+"""+ contains=ntexupVariable

" Comments
syn keyword ntexupTodo TODO FIXME XXX BUG contained
syn match ntexupLineComment "//.*$" contains=ntexupTodo
syn region ntexupBlockComment start="/\*" end="\*/" contains=ntexupTodo

" Highlight Groups Mapping
hi def link ntexupLineComment   Comment
hi def link ntexupBlockComment  Comment
hi def link ntexupTodo          Todo
hi def link ntexupString        String
hi def link ntexupEscape        SpecialChar
hi def link ntexupNumber        Number
hi def link ntexupSymbol        Operator
hi def link ntexupDirective     PreProc
hi def link ntexupVariable      Identifier

hi def link ntexupKwd1          Keyword
hi def link ntexupKwd2          Type
hi def link ntexupAttr          Identifier
hi def link ntexupDoc           Structure

let b:current_syntax = "ntexup"
