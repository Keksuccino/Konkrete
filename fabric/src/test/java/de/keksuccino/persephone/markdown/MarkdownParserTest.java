package de.keksuccino.persephone.markdown;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What every part of the syntax means. {@link MarkdownNotation} explains the expected texts.
 */
class MarkdownParserTest {

    @ParameterizedTest
    @MethodSource({"emphasis", "unclosed", "escapes", "plainText", "colorsAndFonts", "formattingCodes", "links", "images", "headlines", "separators", "lists", "quotes", "codeBlocks", "alignments", "tables", "lineBreaks"})
    void defaultSyntax(String text, String expected) {
        assertEquals(expected, MarkdownNotation.of(MarkdownParser.parse(text)));
    }

    @ParameterizedTest
    @MethodSource({"listExtensions", "callouts"})
    void syntaxWithExtensions(String text, String expected) {
        assertEquals(expected, MarkdownNotation.of(MarkdownParser.parse(text, MarkdownExtensions.ALL)));
    }

    static String[][] emphasis() {
        return new String[][] {
            {"**bold** __bold__ *italic* _italic_ ~~struck~~ ~struck~ ++under++", "{b|bold bold }{i|italic italic }{s|struck struck} {u|under}"},
            {"***both*** plain", "{bi|both}{i| }plain"},
            {"**bold *both* bold** plain", "{b|bold }{bi|both }{b|bold }plain"},
            {"*italic **both** italic* plain", "{i|italic }{bi|both }{i|italic }plain"},
            {"__bold [label](target) and `code`__ rest", "{b|bold }{b ->target|label}{b| and }{code|code}{b| }rest"},
            {"**~~++all++~~** rest", "{bus|all}{b| }rest"},
            {"**first\nsecond** third", "{b|first}\n{b|second }third"},
            {"snake_case_name my__var__name 2_000_000 C++ i++ C++17 2 * 3", "snake_case_name my__var__name 2_000_000 C++ i++ C++17 2 * 3"},
            {"_italic snake_case italic_ and in_side_", "{i|italic snake_case italic }and in_side_"},
            {"un++der++line snake*case*name snake**case**name", "un{u|der}line snake{i|case}name snake{b|case}name"},
            {"这是++重要++的句子", "这是{u|重要}的句子"},
            {"~~a ~ b~~ c", "{s|a ~ b} c"},
            {"~struck~~ plain", "{s|struck}~ plain"},
            {"5 * 3 is **fifteen** and more", "5 * 3 is {b|fifteen }and more"},
            {"**bold *text** and more", "{b|bold *text }and more"},
            {"***bold** and more", "{b|*bold }and more"},
            {"*italic **rest", "{i|italic *}rest"},
            {"_italic \\](some_text) italic_ and more", "{i|italic ](some_text) italic }and more"}
        };
    }

    static String[][] unclosed() {
        return new String[][] {
            {"~~open", "~~open"},
            {"open~~", "open~~"},
            {"a ~~ b", "a ~~ b"},
            {"~~open~", "~~open~"},
            {"~~~", "~~~"},
            {"**open", "**open"},
            {"*open", "*open"},
            {"_open", "_open"},
            {"`open", "`open"},
            {";;open", ";;open"},
            {"%!!uniform%open", "%!!uniform%open"},
            {"%#ff0000%open", "%#ff0000%open"},
            {"[open", "[open"},
            {"[open](target", "[open](target"},
            {"**open \\** text", "*{i|open * }text"},
            {"~~struck~~ ~one~ `code` ~~open and ``", "{s|struck one} {code|code} ~~open and ``"},
            {"`code` and `open\nnext` line", "{code|code} and `open\nnext` line"},
            {"`` a ` b", "`{code| a}  b"},
            {"```\ncode", "```\ncode"},
            {"text\n```\nmore", "text\n```\nmore"},
            {"```\ncode\n```java", "```\ncode\n```java"},
            {"^^^\ntext", "^^^\ntext"},
            {";;;\ntext", ";;;\ntext"}
        };
    }

    static String[][] escapes() {
        return new String[][] {
            {"\\*a\\* \\_b\\_ \\~c\\~ \\`d\\` \\[e\\](f) \\# g \\+\\+h\\+\\+", "*a* _b_ ~c~ `d` [e](f) # g ++h++"},
            {"\\*a\\* \\b \\", "*a* \\b \\"},
            {"C:\\\\Users\\\\.minecraft", "C:\\Users\\.minecraft"},
            {"\\\\*x* and \\\\\\\\*y*", "\\{i|x }and \\\\{i|y}"},
            {"\\\\\\*x*", "\\*x*"},
            {"**bold \\\\** text", "{b|bold \\ }text"},
            {"**bold \\*** text", "{b|bold * }text"},
            {"\\__italic_ rest", "_{i|italic }rest"},
            {"\\# no headline\n\\- no item\n\\> no quote", "# no headline\n- no item\n> no quote"}
        };
    }

    static String[][] plainText() {
        return new String[][] {
            {";;**a** \\*;; **b**", "**a** \\* {b|b}"},
            {"`code ;;plain;; **code**` ;;`plain`;;", "{code|code ;;plain;; **code**} `plain`"},
            {"`one ;;two` three;; four", "{code|one ;;two} three;; four"},
            {"**bold `code ** ` bold** plain", "{b|bold }{code|code **}{b|  bold }plain"},
            {"**bold ;;plain ** ;; bold** plain", "{b|bold }plain **  {b|bold }plain"},
            {"before `**` after **", "before {code|**} after **"},
            {";;;\n**plain**\n# plain\n\nplain\n;;;\n**bold**", "**plain**\n# plain\nblank\nplain\n{b|bold}"},
            {";;one\n\ntwo;; three", "one\nblank\ntwo three"}
        };
    }

    static String[][] colorsAndFonts() {
        return new String[][] {
            {"a %#ff0000%b c%#% d", "a {#ff0000|b c }d"},
            {"%#f00%x%#% %#00ff0080%x%#% %#red%x%#%", "{#ff0000|x }{#00ff00|x }{#ff0000|x}"},
            {"a %!!uniform%b c%!!% d", "a {@minecraft:uniform|b c }d"},
            {"%!!mymod:fonts/title%b%!!%", "{@mymod:fonts/title|b}"},
            {"%!!Not A Font%text%!!%", "%!!Not A Font%text%!!%"},
            {"%#zzz%text%#%", "%#zzz%text%#%"},
            {"%#ff0000%color **bold%#% bold**", "{#ff0000|color }{b #ff0000|bold }{b|bold}"},
            {"_first %!!my_font%font%!!% second_ rest", "{i|first }{i @minecraft:my_font|font }{i|second }rest"},
            {"%!!uniform%%#ff0000%both%#%%!!% none", "{#ff0000 @minecraft:uniform|both}{@minecraft:uniform| }none"},
            {"%!!uniform%%!!%text %#ff0000%%#%text", "text text"},
            {"100% of 50%", "100% of 50%"}
        };
    }

    static String[][] formattingCodes() {
        return new String[][] {
            {"§nOne two\nthree §rplain", "{u|One two}\n{u|three }plain"},
            {"§cred §lbold §ablue§r plain", "{#ff5555|red }{b #ff5555|bold }{#55ff55|blue} plain"},
            {"&cred &Cnot R&B", "{#ff5555|red &Cnot R&B}"},
            {"**§lA §rB** C", "{b|A B }C"},
            {"§c# Headline\n§c> Quote\n&a- Item", "h1 {#ff5555|Headline}\nq1 {#ff5555|Quote}\nq1 li1 DASH {#55ff55|Item}"},
            {"§c| a | b |\n|---|---|\n| c | d |", "table / <{#ff5555|a} <b / <c <d"},
            {"`§cred &cplain` ;;&cred §lbold;;", "{#ff5555 code|red &cplain}{#ff5555| red }{b #ff5555|bold}"},
            {"```\n&cplain §cred\n```", "code &cplain {#ff5555|red}"},
            {"[§clink](https://a.b/?x=1&c=2)", "{#ff5555 ->https://a.b/?x=1&c=2|link}"},
            {"§?unknown §", "§?unknown §"},
            {"§c```\ncode\n§c```\nafter", "code {#ff5555|code}\n{#ff5555|after}"}
        };
    }

    static String[][] links() {
        return new String[][] {
            {"see [two words](https://example.com/a?b=1) now", "see {->https://example.com/a?b=1|two words} now"},
            {"[a](click:open_settings) [b](HOVER: tip ) [c](click:) [d](click:event(1))", "{->click open_settings|a} {->hover tip|b} {->click:|c} {->click event(1)|d}"},
            {"[a [b [c] [d](target) [e", "[a [b [c] {->target|d} [e"},
            {"[a\\]b \\[c](target) d", "{->target|a]b [c} d"},
            {"[a\\](x) and [b](longer target) c", "[a](x) and {->longer target|b} c"},
            {"[the link](https://example.com/Name_(x)) and [label](a(b)c)d)", "{->https://example.com/Name_(x)|the link} and {->a(b)c|label}d)"},
            {"[label `code` **more**](target) rest", "{->target|label }{code ->target|code}{b ->target| more} rest"},
            {"[label `code](inner) more` rest](target) behind", "{->target|label }{code ->target|code](inner) more}{->target| rest} behind"},
            {"[label `code](target) more` rest", "[label {code|code](target) more} rest"},
            {"[](target) x", " x"},
            {"[label] (target) [a](b\nc)", "[label] (target) [a](b\nc)"},
            {"**bold**[link](x)**bold**", "{b|bold}{->x|link}{b|bold}"}
        };
    }

    static String[][] images() {
        return new String[][] {
            {"![caption](a.png)\ntext", "img a.png (caption)\ntext"},
            {"![](a(1).png)", "img a(1).png ()"},
            {"[![Logo (dark)](logo.png)](https://example.com/(page))", "img logo.png (Logo (dark)) ->https://example.com/(page)"},
            {"![a\\]b \\*c\\\\ \\d](image.png)", "img image.png (a]b *c\\ \\d)"},
            {"text ![inline](image.png)", "text !{->image.png|inline}"},
            {"![al[t](image.png)", "![al{->image.png|t}"},
            {"[![alt](image.png)]", "[!{->image.png|alt}]"},
            {"![alt](image.png) text behind it", "img image.png (alt)"}
        };
    }

    static String[][] headlines() {
        return new String[][] {
            {"# One\n## Two\n### Three\n#### Four\n#Five", "h1 One\nh2 Two\nh3 Three\n#### Four\n#Five"},
            {"# Title\n\ntext\n## Second\ndirect\n### Third\n\n\nlast", "h1 Title\ntext\nh2 Second\ndirect\nh3 Third\nblank\nlast"},
            {"# **bold** `code` [link](x)", "h1 {b|bold }{code|code} {->x|link}"},
            {"text # no headline", "text # no headline"}
        };
    }

    static String[][] separators() {
        return new String[][] {
            {"a\n---\nb\n--- - --\n----------", "a\nhr\nb\nhr\nhr"},
            {"--\n---x\nx---\n --- | ---", "--\n---x\nx---\n --- | ---"}
        };
    }

    static String[][] lists() {
        return new String[][] {
            {"- one\n  - two\n    - three\n   - odd\ntext", "li1 DASH one\nli2 DASH two\nli3 DASH three\nli2 DASH odd\ntext"},
            {"-no item\ntext - no item\n- ", "-no item\ntext - no item\nli1 DASH "},
            {"+ plus\n* star\n~ tilde\n1. one\n2) two", "+ plus\n* star\n~ tilde\n1. one\n2) two"},
            {"- one **two** `three`\nfour", "li1 DASH one {b|two }{code|three}\nfour"}
        };
    }

    static String[][] listExtensions() {
        return new String[][] {
            {"+ plus\n* star\n~ tilde\n- dash", "li1 PLUS plus\nli1 ASTERISK star\nli1 TILDE tilde\nli1 DASH dash"},
            {"1. first\n2) second\n007) seventh\n123456789. long\n1234567890. text", "li1 1. first\nli1 2) second\nli1 007) seventh\nli1 123456789. long\n1234567890. text"},
            {"- bullet\n  1. nested\n    + deeper\n      2) deepest", "li1 DASH bullet\nli2 1. nested\nli3 PLUS deeper\nli4 2) deepest"},
            {"+no\n1.no\n1 . no\na 1. no\n1.", "+no\n1.no\n1 . no\na 1. no\n1."},
            {"* item *italic*\n~ other ~struck~\n+ ++under++", "li1 ASTERISK item {i|italic}\nli1 TILDE other {s|struck}\nli1 PLUS {u|under}"},
            {"2 * 3 is six\n* first\n* second", "2 * 3 is six\nli1 ASTERISK first\nli1 ASTERISK second"},
            {"2 * 3 is six\n*rest", "2 {i| 3 is six}\nrest"},
            {"| + added | 1. first |\n| --- | --- |", "table / <added <first"}
        };
    }

    static String[][] quotes() {
        return new String[][] {
            {"> one\n> two\nthree\n\nfour", "q1 one\nq1 two\nq1 three\nblank\nfour"},
            {"> one\n>\n> two\n   \n> three", "q1 one\nq1 blank\nq1 two\nblank\nblank\nq2 three"},
            {"> **a** [c](x)\n> - item\n> # Head\n\nplain", "q1 {b|a }{->x|c}\nq1 - item\nq1 # Head\nblank\nplain"},
            {"> one > two\n>three\n>> four", "q1 one > two\nq1 >three\nq1 >> four"},
            {">\ntext\n>no quote", ">\ntext\n>no quote"},
            {"> one\n```\n> code\n\ncode\n```\ntwo\n\nafter", "q1 one\nq1 code > code\nq1 code \nq1 code code\nq1 two\nblank\nafter"},
            {"§c> one\n§c> two", "q1 {#ff5555|one}\nq1 {#ff5555|two}"},
            {"> [!NOTE]\n> text", "q1 [!NOTE]\nq1 text"}
        };
    }

    static String[][] callouts() {
        return new String[][] {
            {"> [!NOTE]\n> first line\nsecond line\n\nafter", "q1 callout NOTE\nq1 first line\nq1 second line\nblank\nafter"},
            {"> [!tip]\n\n> [!Important]   \n> x\n\n> [!WARNING]\n> x\n\n> [!cAuTiOn]\n> x", "q1 callout TIP\nblank\nq2 callout IMPORTANT\nq2 x\nblank\nq3 callout WARNING\nq3 x\nblank\nq4 callout CAUTION\nq4 x"},
            {"> [!TIP]", "q1 callout TIP"},
            {"> [!UNKNOWN]\n> x\n\n> [!NOTE] text\n\n>  [!NOTE]\n\n> [!NOTES]\n\n> [! NOTE]", "q1 [!UNKNOWN]\nq1 x\nblank\nq2 [!NOTE] text\nblank\nq3  [!NOTE]\nblank\nq4 [!NOTES]\nblank\nq5 [! NOTE]"},
            {"> quote\n> [!NOTE]", "q1 quote\nq1 [!NOTE]"}
        };
    }

    static String[][] codeBlocks() {
        return new String[][] {
            {"```\n**stays** `x`\n\n  second\n```\nafter **bold**", "code **stays** `x`\ncode \ncode   second\nafter {b|bold}"},
            {"```java\ncode\n```\n``` c++ x\nmore\n```   \nafter", "code code\ncode more\nafter"},
            {"```\n```java\ninside\n```\nafter", "code ```java\ncode inside\nafter"},
            {"```code``` text\nmore **bold**\n```", "``{code|code`}` text\nmore {b|bold}\n```"},
            {"```\n# no\n- no\n> no\n| a |\n|---|\n---\n```", "code # no\ncode - no\ncode > no\ncode | a |\ncode |---|\ncode ---"}
        };
    }

    static String[][] alignments() {
        return new String[][] {
            {"^^^\ncentered **bold**\n^^^\nleft\n|||\nright\n|||\nleft", "center centered {b|bold}\nleft\nright right\nleft"},
            {"^^^\n|||\ninside\n|||\n^^^\nafter", "center |||\ncenter inside\ncenter |||\nafter"},
            {"^^^\none\n^^^\ntwo\n^^^\nthree", "center one\ntwo\n^^^\nthree"},
            {"^^^\n```\n^^^\n```\n# Head\n^^^", "center code ^^^\ncenter h1 Head"},
            {"^^^ x\ntext\n^^^", "^^^ x\ntext\n^^^"},
            {"^^^\n| a |\n|---|\n^^^", "center table / <a"}
        };
    }

    static String[][] tables() {
        return new String[][] {
            {"before\n| Left | Center | Right |\n| :-- | :-: | --: |\n| **b** | a \\| b | [l](x) |\nafter", "before\ntable / <Left =Center >Right / <{b|b} =a | b >{->x|l}\nafter"},
            {"a | b\n--|:-:\nc", "table / <a =b\nc"},
            {"| a | b |\n|---|---|\n| one |\n| 1 | 2 | 3 |\n\n| text |", "table / <a <b / <one / <1 <2\nblank\n| text |"},
            {"| a | b |\ntext\n|---|---|", "| a | b |\ntext\n|---|---|"},
            {"# Title\n| a |\n|---|\ntext", "h1 Title\ntable / <a\ntext"},
            {"| a |\n|---|\n| b |\n|---|", "table / <a / <b\n|---|"},
            {"| `a \\| b` | c |\n|---|---|\n| ![img](x.png) | # no |", "table / <{code|a \\| b} <c / <img x.png (img) <no"},
            {"| [![img](x.png)](u) | b |\n|---|---|\n| c |", "table / <img x.png (img) ->u <b / <c"},
            {"| a | b \\|\n| --- | --- |\n| | |", "table / <a <b | / < <"},
            {"| a \n| b |\n|---|", "| a \ntable / <b"},
            {"> | a |\n> |---|", "q1 | a |\nq1 |---|"}
        };
    }

    static String[][] lineBreaks() {
        return new String[][] {
            {"a\n\n\nb\n\n\n", "a\nblank\nblank\nb"},
            {"a\r\nb\rc", "a\nb\nc"},
            {"\n\na", "blank\nblank\na"}
        };
    }

}
