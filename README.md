# NotePad期中实验总结

## 1. 时间戳的添加与展示

- Provider 在插入笔记时为创建时间与修改时间设置默认值。
- 列表页在每个项中展示“创建于”“修改于”，同日显示时分，跨日显示月日。
![alt text](image.png)
关键代码（路径相对 `app/src/main/java`）：

`NotePadProvider.java`（插入默认时间）

```java
/**
 * 插入笔记时设置创建/修改时间默认值
 */
@Override
public Uri insert(Uri uri, ContentValues initialValues) {
    ContentValues values = initialValues != null ? new ContentValues(initialValues) : new ContentValues();

    Long now = System.currentTimeMillis();

    if (!values.containsKey(NotePad.Notes.COLUMN_NAME_CREATE_DATE)) {
        values.put(NotePad.Notes.COLUMN_NAME_CREATE_DATE, now);
    }
    if (!values.containsKey(NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE)) {
        values.put(NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE, now);
    }
    if (!values.containsKey(NotePad.Notes.COLUMN_NAME_TITLE)) {
        Resources r = Resources.getSystem();
        values.put(NotePad.Notes.COLUMN_NAME_TITLE, r.getString(android.R.string.untitled));
    }
    if (!values.containsKey(NotePad.Notes.COLUMN_NAME_NOTE)) {
        values.put(NotePad.Notes.COLUMN_NAME_NOTE, "");
    }
    // ... 插入逻辑
}
```

`NotesList.java`（列表项绑定时间展示）

```java
/**
 * 列表项绑定：展示标题、创建时间、修改时间
 */
@Override
public void bindView(View view, Context context, Cursor cursor) {
    TextView titleView = view.findViewById(android.R.id.text1);
    titleView.setText(cursor.getString(COLUMN_INDEX_TITLE));

    TextView createdTimeView = view.findViewById(R.id.text_created_time);
    long createdTime = cursor.getLong(COLUMN_INDEX_CREATE_DATE);
    createdTimeView.setText("创建于: " + formatTime(createdTime));

    TextView modifiedTimeView = view.findViewById(R.id.text_modified_time);
    long modifiedTime = cursor.getLong(COLUMN_INDEX_MODIFICATION_DATE);
    modifiedTimeView.setText("修改于: " + formatTime(modifiedTime));
}

private String formatTime(long time) {
    if (time == 0) return "";
    // 如果是今天，显示时间；否则显示日期
    if (DateUtils.isToday(time)) {
        return DateFormat.format("HH:mm", time).toString();
    } else {
        return DateFormat.format("MM-dd", time).toString();
    }
}
```

---

## 2. 搜索功能的添加（内联搜索）

- 顶部栏将搜索作为 `SearchView` 的内联组件，折叠态显示图标、展开后直接输入。
- 搜索按标题与内容模糊匹配，实时刷新列表；关闭或折叠时清空搜索。
![alt text](image-1.png)
关键代码：

`res/menu/toolbar_menu.xml`（菜单项定义）

```xml
<!-- 顶部栏内联搜索：折叠态显示图标，展开态显示输入框 -->
<item
    android:id="@+id/menu_toolbar_search"
    android:title="搜索"
    app:icon="@android:drawable/ic_menu_search"
    app:showAsAction="always|collapseActionView"
    app:actionViewClass="android.support.v7.widget.SearchView" />
```

`NotesList.java`（绑定与查询）

```java
/**
 * 顶部栏内联搜索绑定与监听
 */
final MenuItem searchItem = toolbar.getMenu().findItem(R.id.menu_toolbar_search);
final SearchView searchView = (SearchView) MenuItemCompat.getActionView(searchItem);
if (searchView != null) {
    searchView.setQueryHint("搜索标题或内容");
    searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
        public boolean onQueryTextSubmit(String q) { mSearchQuery = q.trim(); refreshNotesList(); return true; }
        public boolean onQueryTextChange(String t) { mSearchQuery = t.trim(); refreshNotesList(); return true; }
    });
    searchView.setOnCloseListener(() -> { mSearchQuery = ""; refreshNotesList(); return false; });
}

/**
 * 根据搜索与分类组合 WHERE 条件刷新列表
 */
private void refreshNotesList() {
    ArrayList<String> parts = new ArrayList<>();
    ArrayList<String> args = new ArrayList<>();

    if (mSearchQuery != null && !mSearchQuery.isEmpty()) {
        parts.add(NotePad.Notes.COLUMN_NAME_TITLE + " LIKE ? OR " + NotePad.Notes.COLUMN_NAME_NOTE + " LIKE ?");
        String p = "%" + mSearchQuery + "%"; args.add(p); args.add(p);
    }
    if (mCategoryId >= 0) { // -1 表示“全部”
        parts.add(NotePad.Notes.COLUMN_NAME_CATEGORY_ID + " = ?");
        args.add(String.valueOf(mCategoryId));
    }

    String selection = parts.isEmpty() ? null : android.text.TextUtils.join(" AND ", parts);
    String[] selectionArgs = args.isEmpty() ? null : args.toArray(new String[0]);

    Cursor cursor = managedQuery(getIntent().getData(), PROJECTION, selection, selectionArgs, NotePad.Notes.DEFAULT_SORT_ORDER);
    mAdapter.changeCursor(cursor);
}
```

---

## 3. UI 的美化（顶部栏与列表交互）

- 顶部栏仅保留搜索图标、增加分类图标；
- 列表项支持 QQ 式左滑显示“置顶/删除”，同时支持右滑收起；轻触打开编辑页面。
- 置顶以星标显示，标题右侧显式可见；置顶使用 `pinned` 字段。
![alt text](image-2.png)
![alt text](image-3.png)
编辑页面美化（相应输入，添加自动保存功能）
![alt text](image-4.png)
关键代码：

`res/layout/noteslist_item.xml`（前景卡片 + 背后操作区 + 星标）

```xml
<!-- 背后操作区 -->
<LinearLayout
    android:id="@+id/actions_container"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:gravity="end|center_vertical"
    android:orientation="horizontal"
    android:paddingEnd="8dp"
    android:clipToPadding="false" />

<!-- 前景卡片 -->
<android.support.v7.widget.CardView
    android:id="@+id/content_container"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    app:cardUseCompatPadding="false"
    app:cardElevation="4dp"
    app:cardBackgroundColor="@color/cardBackground">
    <!-- 标题行：左标题，右侧置顶星标 -->
    <LinearLayout ...>
        <TextView android:id="@android:id/text1" android:layout_weight="1" ... />
        <ImageView android:id="@+id/image_pinned" android:src="@android:drawable/btn_star_big_on" android:visibility="gone" />
    </LinearLayout>
</android.support.v7.widget.CardView>
```

`NotesList.java`（左滑展开、右滑收起、轻触打开、置顶切换与星标）

```java
/**
 * 列表项手势：左滑显示操作、右滑收起、轻触打开编辑页
 */
content.setOnTouchListener(new View.OnTouchListener() {
    float downX, downY, startTx; boolean swiping; int actionsWidth;
    final int fixedWidth = (int)(160 * view.getResources().getDisplayMetrics().density);
    public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); startTx = content.getTranslationX();
                v.getParent().requestDisallowInterceptTouchEvent(true);
                actionsWidth = actions.getWidth(); if (actionsWidth <= 0) actionsWidth = fixedWidth;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX;
                if (dx < -10 || (startTx < 0 && dx > 10)) swiping = true;
                if (swiping) {
                    float tx = Math.max(-actionsWidth, Math.min(0, startTx + dx));
                    content.setTranslationX(tx);
                    actions.setVisibility(tx < 0 ? View.VISIBLE : View.INVISIBLE);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (swiping) {
                    float tx = content.getTranslationX();
                    float target = (Math.abs(tx) > (actionsWidth * 0.33f)) ? -actionsWidth : 0f;
                    content.animate().translationX(target).setDuration(180)
                           .setListener(new AnimatorListenerAdapter() {
                               public void onAnimationEnd(Animator a) {
                                   actions.setVisibility(content.getTranslationX() == 0f ? View.INVISIBLE : View.VISIBLE);
                               }
                           });
                    swiping = false; return true;
                } else {
                    if (Math.abs(e.getX() - downX) < 8 && Math.abs(e.getY() - downY) < 8 && content.getTranslationX() == 0f) {
                        startActivity(new Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(getIntent().getData(), noteId)));
                        return true;
                    }
                }
                break;
        }
        return false;
    }
});

/**
 * 切换置顶状态（0/1），并展示星标
 */
int pinned = cursor.getInt(cursor.getColumnIndex(NotePad.Notes.COLUMN_NAME_PINNED));
view.findViewById(R.id.image_pinned).setVisibility(pinned == 1 ? View.VISIBLE : View.GONE);
View pin = view.findViewById(R.id.action_pin);
if (pin instanceof TextView) ((TextView) pin).setText(pinned == 1 ? "取消置顶" : "置顶");
pin.setOnClickListener(v -> { togglePinned(noteId, pinned == 1 ? 0 : 1); content.animate().translationX(0).setDuration(160); });
```

`NotePad.java`（默认排序与置顶字段）

```java
/**
 * 默认排序：先置顶，再按修改时间降序
 */
public static final String DEFAULT_SORT_ORDER = "pinned DESC, modified DESC";

/**
 * 置顶标记字段
 */
public static final String COLUMN_NAME_PINNED = "pinned";
```

### QQ滑动与编辑页更新

- 列表项：改为“前景内容区 + 背后操作区”结构，左滑展开“置顶/删除”，右滑收起；内容区白底并有轻微 `elevation`，默认盖住操作区。
- 编辑页：切换到 Material 风格，Toolbar 集成“保存/删除/回退/更改分类”，标题内联编辑并自动保存（防抖 1500ms）。

`res/layout/noteslist_item.xml`（FrameLayout 结构）

```xml
<!--
/**
 * QQ式滑动：右侧操作区（置顶/删除）+ 左侧内容区，可左右滑展开/收起
 */
-->
<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="wrap_content">

  <!-- 操作区：固定在右侧 -->
  <LinearLayout
      android:id="@+id/item_actions"
      android:layout_width="wrap_content"
      android:layout_height="match_parent"
      android:orientation="horizontal"
      android:gravity="end|center_vertical">
    <TextView android:id="@+id/item_action_pin" android:layout_width="80dp" android:layout_height="match_parent" android:text="置顶" android:gravity="center" />
    <TextView android:id="@+id/item_action_delete" android:layout_width="80dp" android:layout_height="match_parent" android:text="删除" android:gravity="center" />
  </LinearLayout>

  <!-- 内容区：白底，translationX 左移暴露操作区 -->
  <RelativeLayout
      android:id="@+id/item_content"
      android:layout_width="match_parent"
      android:layout_height="wrap_content"
      android:minHeight="?android:attr/listPreferredItemHeight"
      android:padding="12dp"
      android:background="@android:color/white"
      android:elevation="2dp">
    <TextView android:id="@+id/item_title" />
    <TextView android:id="@+id/item_time" />
    <TextView android:id="@+id/item_category_badge" />
    <ImageView android:id="@+id/item_star" />
  </RelativeLayout>
</FrameLayout>
```

`NotesList.java`（每行滑动与操作绑定）

```java
// 左滑展开、右滑收起；点击内容打开；点击置顶/删除执行操作后收起
content.setOnTouchListener(new View.OnTouchListener(){ /* 计算 translationX 于 [-actionsWidth,0]，按照 0.5f 阈值展开/收起 */ });
btnPin.setText(pinned==1?"取消置顶":"置顶");
btnPin.setOnClickListener(v -> { int nv=pinned==1?0:1; star.setImageResource(nv==1?android.R.drawable.btn_star_big_on:android.R.drawable.btn_star_big_off); btnPin.setText(nv==1?"取消置顶":"置顶"); togglePinned(id,nv); closeContent(content); });
btnDel.setOnClickListener(v -> { Uri u=ContentUris.withAppendedId(NotePad.Notes.CONTENT_URI,id); getContentResolver().delete(u,null,null); refreshList(); closeContent(content); });
```

`res/layout/note_editor.xml`（Material 编辑页骨架）

```xml
<androidx.coordinatorlayout.widget.CoordinatorLayout>
  <com.google.android.material.appbar.AppBarLayout>
    <androidx.appcompat.widget.Toolbar android:id="@+id/editor_toolbar" app:title="编辑" />
  </com.google.android.material.appbar.AppBarLayout>
  <LinearLayout app:layout_behavior="@string/appbar_scrolling_view_behavior">
    <com.google.android.material.textfield.TextInputLayout android:hint="标题">
      <com.google.android.material.textfield.TextInputEditText android:id="@+id/title_edit" />
    </com.google.android.material.textfield.TextInputLayout>
    <TextView android:id="@+id/save_status" android:text="已保存" />
    <view class="com.example.android.notepad.NoteEditor$LinedEditText" android:id="@+id/note" />
  </LinearLayout>
</androidx.coordinatorlayout.widget.CoordinatorLayout>
```

`NoteEditor.java`（Toolbar 菜单 + 自动保存 + 更改分类入口）

```java
tb.inflateMenu(R.menu.editor_options_menu);
tb.setOnMenuItemClickListener(item -> { switch(item.getItemId()){
  case R.id.menu_save: mSaveStatus.setText("正在保存..."); mHandler.removeCallbacks(mAutoSave); mHandler.post(mAutoSave); return true;
  case R.id.menu_delete: deleteNote(); finish(); return true;
  case R.id.menu_revert: cancelNote(); return true;
  case R.id.menu_change_category: showSelectCategoryDialog(); return true; } return false; });

// 自动保存（防抖 1500ms）
private void scheduleAutoSave(){ mHandler.removeCallbacks(mAutoSave); mHandler.postDelayed(mAutoSave, 1500); }
```

---

## 4. 笔记的分类（创建/切换/移动/编辑页设置）

- 数据结构：笔记表新增 `category_id` 字段；新增分类表 `categories(_id, name)`。
- Provider 支持分类的 CRUD 与 URI；升级与容错确保旧库平滑过渡。
- 列表顶部栏“分类”图标可选择“全部/未分类/已有分类/新建分类”，与搜索联合筛选。
- 列表项长按支持“移动到分类”；编辑页也可设置分类。
笔记分类切换：
![alt text](image-5.png)
新建分类页面：
![alt text](image-6.png)
针对分类进行标签突出显示：
![alt text](image-7.png)
关键代码：

`NotePad.java`（合约与字段）

```java
/**
 * 笔记所属分类ID
 */
public static final String COLUMN_NAME_CATEGORY_ID = "category_id";

/**
 * 分类表合约
 */
public static final class Categories implements BaseColumns {
    public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/categories");
    public static final String CONTENT_TYPE = "vnd.android.cursor.dir/vnd.google.category";
    public static final String CONTENT_ITEM_TYPE = "vnd.android.cursor.item/vnd.google.category";
    public static final String TABLE_NAME = "categories";
    public static final String COLUMN_NAME_NAME = "name";
}
```

`NotePadProvider.java`（建表、排序与容错）

```java
/**
 * 数据库初始化：notes + categories
 */
db.execSQL("CREATE TABLE notes (\n" +
    "_id INTEGER PRIMARY KEY,\n" +
    "title TEXT, note TEXT,\n" +
    "created INTEGER, modified INTEGER,\n" +
    "pinned INTEGER DEFAULT 0,\n" +
    "category_id INTEGER DEFAULT 0\n" +
")");
db.execSQL("CREATE TABLE categories (\n" +
    "_id INTEGER PRIMARY KEY,\n" +
    "name TEXT\n" +
")");

/**
 * 分类与笔记的默认排序；并容错补齐缺列/缺表
 */
SQLiteDatabase db = mOpenHelper.getReadableDatabase();
try { db.execSQL("ALTER TABLE notes ADD COLUMN pinned INTEGER DEFAULT 0"); } catch (SQLException ignored) {}
try { db.execSQL("ALTER TABLE notes ADD COLUMN category_id INTEGER DEFAULT 0"); } catch (SQLException ignored) {}
try { db.execSQL("CREATE TABLE IF NOT EXISTS categories (_id INTEGER PRIMARY KEY, name TEXT)"); } catch (SQLException ignored) {}

String orderBy = TextUtils.isEmpty(sortOrder)
    ? ((match == CATEGORIES || match == CATEGORY_ID) ? (NotePad.Categories.COLUMN_NAME_NAME + " COLLATE NOCASE ASC")
                                                    : NotePad.Notes.DEFAULT_SORT_ORDER)
    : sortOrder;
```

`NotesList.java`（顶部分类切换与长按移动）

```java
/**
 * 分类图标点击：选择“全部/未分类/已有分类/新建分类”
 */
private int mCategoryId = -1; // -1=全部, 0=未分类
private void showCategoryDialog() {
    Cursor c = managedQuery(NotePad.Categories.CONTENT_URI, new String[]{ NotePad.Categories._ID, NotePad.Categories.COLUMN_NAME_NAME }, null, null, null);
    ArrayList<String> names = new ArrayList<>(); ArrayList<Integer> ids = new ArrayList<>();
    names.add("全部"); ids.add(-1); names.add("未分类"); ids.add(0);
    if (c != null) for (c.moveToFirst(); !c.isAfterLast(); c.moveToNext()) { names.add(c.getString(c.getColumnIndex(NotePad.Categories.COLUMN_NAME_NAME))); ids.add(c.getInt(c.getColumnIndex(NotePad.Categories._ID))); }
    names.add("新建分类..."); ids.add(-2);
    new AlertDialog.Builder(this).setTitle("选择分类")
        .setItems(names.toArray(new String[0]), (d, w) -> { int selId = ids.get(w); if (selId == -2) showCreateCategoryDialog(); else { mCategoryId = selId; refreshNotesList(); } })
        .show();
}

/**
 * 代码的功能
 * 更新笔记的分类ID并刷新列表
 */
private void updateNoteCategory(long noteId, int categoryId) {
    Uri noteUri = ContentUris.withAppendedId(getIntent().getData(), noteId);
    ContentValues v = new ContentValues(); v.put(NotePad.Notes.COLUMN_NAME_CATEGORY_ID, categoryId);
    getContentResolver().update(noteUri, v, null, null); refreshNotesList();
}
```

`NoteEditor.java`（编辑页设置分类）

```java
/**
 * 为当前笔记更新分类ID并通知小部件刷新
 */
private void updateCurrentNoteCategory(int categoryId) {
    if (mUri == null) return;
    ContentValues v = new ContentValues(); v.put(NotePad.Notes.COLUMN_NAME_CATEGORY_ID, categoryId);
    getContentResolver().update(mUri, v, null, null);
sendBroadcast(new Intent(NoteWidgetProvider.ACTION_REFRESH));
}
```

### 新建分类（名称 + RGB颜色圆盘 + 亮度滑条）

- 对话框从“列表单选颜色”升级为“名称 + HSV颜色圆盘 + 亮度滑条”，右侧预览实时更新；保存后立即生效并用于列表彩色标签。
- 同样的对话框已在编辑页“分类”菜单中复用，支持直接新建并应用到当前笔记。

`res/layout/dialog_new_category_color_wheel.xml`

```xml
<LinearLayout>
  <com.google.android.material.textfield.TextInputLayout android:hint="分类名称">
    <com.google.android.material.textfield.TextInputEditText android:id="@+id/input_category_name" />
  </com.google.android.material.textfield.TextInputLayout>
  <com.example.android.notepad.ColorWheelView android:id="@+id/color_wheel" android:layout_width="260dp" android:layout_height="260dp" />
  <LinearLayout>
    <SeekBar android:id="@+id/brightness_seek" android:max="100" android:progress="100" />
    <View android:id="@+id/color_preview" android:layout_width="36dp" android:layout_height="36dp" />
  </LinearLayout>
</LinearLayout>
```

`ColorWheelView.java`

```java
/**
 * 代码的功能
 * HSV颜色圆盘：角度→色相，半径→饱和度；亮度由滑条设置
 */
selectedColor = Color.HSVToColor(new float[]{hue, sat, value});
if (listener != null) listener.onColorChanged(selectedColor);
```

`NotesList.java`（调用新建分类对话框）

```java
View v = LayoutInflater.from(this).inflate(R.layout.dialog_new_category_color_wheel, null);
TextView name = v.findViewById(R.id.input_category_name);
ColorWheelView wheel = v.findViewById(R.id.color_wheel);
SeekBar seek = v.findViewById(R.id.brightness_seek);
View preview = v.findViewById(R.id.color_preview);
final int[] chosen = {0xFF607D8B};
wheel.setOnColorChangedListener(c -> { chosen[0]=c; preview.setBackgroundColor(c); });
seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){ public void onProgressChanged(SeekBar s,int p,boolean f){ wheel.setBrightness(Math.max(5,p)/100f); chosen[0]=wheel.getSelectedColor(); preview.setBackgroundColor(chosen[0]); } public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){} });
new AlertDialog.Builder(this).setTitle("新建分类").setView(v)
  .setPositiveButton("确定", (d,w) -> { ContentValues cv = new ContentValues(); cv.put(NotePad.Categories.COLUMN_NAME_NAME, name.getText().toString().trim()); cv.put(NotePad.Categories.COLUMN_NAME_COLOR, chosen[0]); getContentResolver().insert(NotePad.Categories.CONTENT_URI, cv); refreshCategoriesCache(); refreshList(); })
  .setNegativeButton("取消", null).show();
```

---

## 5. 笔记便签的添加（桌面 App Widget）

- 可将某条笔记固定为桌面组件，显示标题与内容摘要；点击组件打开该笔记编辑页。
- 配置页选择笔记；编辑页更新后支持刷新组件。
- 桌面小组件
添加小组件：桌面设置-应用-桌面组件-添加
![img_8.png](img_8.png)
选择需要添加的笔记：
![img_9.png](img_9.png)
笔记在桌面的概览：
![img_10.png](img_10.png)

关键代码：

`res/layout/note_widget.xml`（组件布局）

```xml
<!--
/**
 * 桌面笔记小部件的布局：显示标题与内容摘要
 */
-->
<LinearLayout ...>
  <TextView android:id="@+id/widget_title" ... />
  <TextView android:id="@+id/widget_content" ... />
</LinearLayout>
```

`res/xml/note_widget_info.xml`（组件元数据）

```xml
<appwidget-provider
    android:minWidth="200dp"
    android:minHeight="110dp"
    android:updatePeriodMillis="0"
    android:initialLayout="@layout/note_widget"
    android:configure="com.example.android.notepad.NoteWidgetConfigureActivity"
    android:resizeMode="horizontal|vertical"
    android:widgetCategory="home_screen" />
```

`NoteWidgetProvider.java`（Provider）

```java
/**
 * 代码的功能
 * 笔记桌面小部件 Provider：根据保存的笔记ID更新标题与内容，并支持点击打开编辑页
 */
public static void updateWidget(Context context, AppWidgetManager mgr, int appWidgetId) {
    RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.note_widget);
    long noteId = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_PREFIX_NOTE_ID + appWidgetId, -1);
    String title = "选择一个笔记", content = "用于显示笔记内容摘要";
    if (noteId > -1) {
        Uri noteUri = Uri.withAppendedPath(NotePad.Notes.CONTENT_URI, String.valueOf(noteId));
        Cursor c = context.getContentResolver().query(noteUri,
            new String[]{ NotePad.Notes.COLUMN_NAME_TITLE, NotePad.Notes.COLUMN_NAME_NOTE }, null, null, null);
        if (c != null) { if (c.moveToFirst()) { title = c.getString(c.getColumnIndex(NotePad.Notes.COLUMN_NAME_TITLE)); content = c.getString(c.getColumnIndex(NotePad.Notes.COLUMN_NAME_NOTE)); } c.close(); }
        PendingIntent pi = PendingIntent.getActivity(context, appWidgetId, new Intent(Intent.ACTION_EDIT, noteUri), PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.widget_title, pi);
        views.setOnClickPendingIntent(R.id.widget_content, pi);
    }
    views.setTextViewText(R.id.widget_title, title == null ? "" : title);
    views.setTextViewText(R.id.widget_content, content == null ? "" : content);
    mgr.updateAppWidget(appWidgetId, views);
}
```

`AndroidManifest.xml`（注册）

```xml
<!-- 桌面笔记小部件配置页 -->
<activity android:name="com.example.android.notepad.NoteWidgetConfigureActivity">
    <intent-filter>
        <action android:name="android.appwidget.action.APPWIDGET_CONFIGURE" />
    </intent-filter>
</activity>

<!-- 桌面笔记小部件 Provider -->
<receiver android:name="com.example.android.notepad.NoteWidgetProvider" android:label="笔记小部件">
    <intent-filter>
        <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
        <action android:name="com.example.android.notepad.ACTION_UPDATE_NOTE_WIDGET" />
    </intent-filter>
    <meta-data android:name="android.appwidget.provider" android:resource="@xml/note_widget_info" />
</receiver>
```

---

## 小结与可拓展方向

- 旧库升级与容错：Provider 在 `query()` 里补齐缺列/缺表，避免因“no such column”导致闪退。
- 排序策略：默认 `pinned DESC, modified DESC`；分类列表按名称升序。
- 交互参数可调：左/右滑阈值与动画阈值（1/3 宽度）可按需要微调；轻触阈值为 8px。

李翔宇BackMore2 2025.11.25
