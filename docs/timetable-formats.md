# 课表格式调研与适配边界

调研日期：2026-11-14。官方公开说明展示了多种导出形态，不能据此推断任何一个解析器能覆盖“国内大部分学校”。适配按具体文件结构进行，而不是只按厂商品牌。

## 官方依据

- 广东技术师范大学《正方 JAVA 教务管理系统操作指引》提供课表批量输出 Excel / PDF 的说明：[原文](https://jwc.gpnu.edu.cn/__local/4/56/7B/AE2DB9C3648F63B5704C5948C17_5AE32F59_355D26.pdf)。因此支持 XLS/XLSX 文件读取，但矩阵和列表仍需区分。
- 海南大学《教务系统使用手册》展示星期×节次矩阵，并指出部分实践课程没有具体时间地点：[原文](https://ugs.hainanu.edu.cn/__local/1/F1/BE/E20E88E7A29D7C8B8DCF6871406_796627A1_952048.pdf)。未定时间地点不能据此生成教室占用。
- 厦门大学嘉庚学院《校园信息系统使用说明》介绍课表和 iCalendar 导出，并提醒区分单双周：[原文](https://jwb.xujc.com/_upload/article/files/a5/c3/9935fd9340e696b2afe65574d3e7/f19ce9f1-055e-4253-a361-ed601b6d3183.pdf)。ICS 是实际存在的另一类导出，但本版没有实现其 RRULE/EXDATE 等完整语义，因此显式拒绝，不做有损猜测。
- 中国科学院大学教务说明展示课程列表中的周次、上课时间、教室等字段：[原文](https://nao.cas.cn/jypy/jy/202601/P020260114533701367398.pdf)。这是本版标准列表模型的依据之一。
- 山东科技大学的强智 V8.0 学生使用手册展示学期理论课表与教学周历入口：[原文](https://jnxq.sdust.edu.cn/__local/2/1C/C2/0638E005F92D1ED83C0CE1DFFC5_42E0ED93_B3F7D.pdf?e=.pdf)。这不能证明所有强智版本具有相同导出字段；需要通过映射适配实际导出文件。
- 华东师范大学官方开发者平台提供按周展开的教学课表数据：[原文](https://developer.ecnu.edu.cn/vitepress/data/categorylevelapi/education.html)。学校正式 API 需要按学校授权接入，本项目不获取教务账号、不绕过登录。

Excel 解析使用 [Apache POI WorkbookFactory / DataFormatter](https://poi.apache.org/components/spreadsheet/quick-guide.html)，CSV 使用 [Apache Commons CSV](https://commons.apache.org/proper/commons-csv/apidocs/org/apache/commons/csv/CSVParser.html)。

## 当前支持

| 字段 | 常见列名 / JSON 键 | 规则 |
|---|---|---|
| course | 课程名称、课程名、课程、courseName、kcmc | 必填 |
| room | 教室、教室号、上课地点、场地名称、roomNumber、cdmc、jsmc | 必须精确匹配现有教室或明确的别名 |
| weekday | 星期、星期几、上课星期、dayOfWeek、xqj | 1–7 / 周一 / 星期一等 |
| weeks | 周次、上课周次、weeks、weekRange、zcd、zc | 必填，不能将空值默认为全学期 |
| periods | 节次、上课节次、periods、jcs、jc | 按学期节次表转换，例如 1-2、1,3 |
| start / end | 开始时间 / 结束时间、startTime / endTime | 可代替节次，格式 HH:mm |
| teacher | 教师、任课教师、教师姓名、teacher、xm、jsxm | 可选 |

上传支持 UTF-8（可带 BOM）、GB18030；Excel 中纯数字教室号若已丢失前导零，需在别名中明确恢复。HTML 仅抽取表格文本，不执行脚本。以 `.xls` 为扩展名的 HTML 表格也可读取。

自定义表头映射 JSON：`{"course":"科目","room":"教学地点"}`。教室别名 JSON：`{"六号楼101":"060101"}`。JSON 输入支持根数组、`kbList` 数组、`data` 数组；字段名相同不代表全部学校的 API 语义相同，预览必须核对。

## 周次与特殊日期

- `1-8` 与 `9-16` 可将课程拆成前后半学期。
- `1-16(单)` = 1,3,5,7,9,11,13,15；单双按**教学周序号**，不是自然周。
- `1-8,10-16` 会排除第9周。
- `1-5(单),8-12(双)` 每段独立处理单双标记；如多个分段都为单周，请每段明确写“单”。
- 停课：`exceptions: {"2026-10-01": null}`。
- 补课：`exceptions: {"2026-10-10":"2026-10-07"}` 表示实际10月10日使用10月7日的教学周与星期。若原日期也停课，需同时添加原日期的 null。
- 时间区间使用 `[开始,结束)`，相邻课程、预约不重叠。节次分别展开，课间不被整段课程占用。
- 修改学期日期、总周数、调休后，会事务性重建课程日期；已有预约/课程冲突会阻止修改。节次已转换为时刻，修改作息时间后需撤销受影响批次再导入。

## 不自动猜测

未实现任意矩阵、PDF、Word、图片 OCR 或 ICS 递归规则解析。此类文件需先导出列表或使用 CSV 模板。对于学校独有文本（连排、实习周、地点待定、临时借用、复杂多校区作息），以预览错误为准，拆成明确的课程安排后导入。针对具体学校追加适配器时，应提供脱敏的真实样本和对应预期结果。
