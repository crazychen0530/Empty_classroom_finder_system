# 空教室查询流程图

```mermaid
flowchart TD
    A([开始]) --> B[进入空教室查询页面]
    B --> C[填写查询条件]
    C --> D[提交查询]
    D --> E[系统筛选符合条件的教室]
    E --> F{是否有符合条件的教室?}

    F -- 否 --> G[显示暂无空教室]
    F -- 是 --> H[判断当前时间段是否有课程占用]
    H --> I[排除正在上课的教室]
    I --> J[获取教室当前人数]
    J --> K{是否设置人数占有率限制?}

    K -- 是 --> L[排除人数占有率过高的教室]
    K -- 否 --> M[保留当前查询结果]
    L --> N{是否还有可用教室?}
    M --> N

    N -- 否 --> G
    N -- 是 --> O[展示空教室列表]
    O --> P[用户查看详情或进行预约]
    P --> Q([结束])
    G --> Q
```

## 流程说明

1. 用户进入空教室查询页面，填写校区、教学楼、楼层、容量、人数占有率等查询条件。
2. 系统根据用户提交的条件筛选教室。
3. 如果没有符合基础条件的教室，页面直接显示“暂无空教室”。
4. 如果存在符合条件的教室，系统继续判断当前时间段是否有课程占用，并排除正在上课的教室。
5. 系统获取剩余教室的当前人数。
6. 如果用户设置了人数占有率限制，系统继续排除人数占有率过高的教室。
7. 最终如果存在可用教室，页面展示空教室列表；否则显示“暂无空教室”。
8. 用户可以在查询结果中查看人数详情，或继续进行教室预约。

## 相关代码位置

- 前端页面：`web/index.html`
- 查询接口：`src/main/java/com/campus/controller/ClassroomController.java`
- 查询业务逻辑：`src/main/java/com/campus/service/ClassroomService.java`
- 教室数据查询：`src/main/java/com/campus/mapper/ClassroomMapper.java`
- 课表占用查询：`src/main/java/com/campus/service/TimetableService.java`
- 实时人数查询：`src/main/java/com/campus/mapper/RealTimeUsageMapper.java`
