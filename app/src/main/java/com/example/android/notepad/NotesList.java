/*
 * Copyright (C) 2007 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.android.notepad;

import com.example.android.notepad.NotePad;

import android.app.ListActivity;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.ContextMenu;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ContextMenu.ContextMenuInfo;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.SimpleCursorAdapter;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.appcompat.widget.Toolbar;
import androidx.appcompat.widget.SearchView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import android.view.LayoutInflater;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.view.MotionEvent;
import android.util.SparseArray;


/**
 * Displays a list of notes. Will display notes from the {@link Uri}
 * provided in the incoming Intent if there is one, otherwise it defaults to displaying the
 * contents of the {@link NotePadProvider}.
 *
 * NOTE: Notice that the provider operations in this Activity are taking place on the UI thread.
 * This is not a good practice. It is only done here to make the code more readable. A real
 * application should use the {@link android.content.AsyncQueryHandler} or
 * {@link android.os.AsyncTask} object to perform operations asynchronously on a separate thread.
 */
public class NotesList extends ListActivity {

    // For logging and debugging
    private static final String TAG = "NotesList";

    /**
     * The columns needed by the cursor adapter
     */
    private static final String[] PROJECTION = new String[] {
            NotePad.Notes._ID,               // 0
            NotePad.Notes.COLUMN_NAME_TITLE, // 1
            NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE, // 2
            NotePad.Notes.COLUMN_NAME_PINNED, // 3
            NotePad.Notes.COLUMN_NAME_CATEGORY_ID // 4
    };

    /** The index of the title column */
    private static final int COLUMN_INDEX_TITLE = 1;
    private static final int COLUMN_INDEX_MODIFIED = 2;
    private static final int COLUMN_INDEX_PINNED = 3;
    private static final int COLUMN_INDEX_CATEGORY_ID = 4;

    /** 搜索与分类状态 */
    private String mSearchQuery = null;
    private int mCategoryId = -1; // -1 表示全部，0 未分类，其它为具体分类

    /** 分类缓存：id -> (name,color) */
    private static class CategoryMeta { String name; int color; }
    private SparseArray<CategoryMeta> mCategories = new SparseArray<>();

    /**
     * onCreate is called when Android starts this Activity from scratch.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // The user does not need to hold down the key to use menu shortcuts.
        setDefaultKeyMode(DEFAULT_KEYS_SHORTCUT);

        /**
         * 代码的功能
         * 设置自定义列表页布局（包含 Toolbar 与 FAB），同时满足 ListActivity 对 @android:id/list 的要求
         */
        setContentView(R.layout.activity_notes_list);

        // 加载分类缓存
        refreshCategoriesCache();

        /**
         * 代码的功能
         * 初始化 Toolbar 菜单：搜索与分类切换
         */
        Toolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            toolbar.inflateMenu(R.menu.toolbar_menu);
            toolbar.setOnMenuItemClickListener(item -> {
                int id = item.getItemId();
                if (id == R.id.menu_toolbar_category) {
                    showCategoryDialog();
                    return true;
                }
                return false;
            });
            SearchView sv = (SearchView) toolbar.getMenu().findItem(R.id.menu_toolbar_search).getActionView();
            if (sv != null) {
                sv.setQueryHint("搜索标题或内容...");
                sv.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        mSearchQuery = query;
                        refreshList();
                        return true;
                    }

                    @Override
                    public boolean onQueryTextChange(String newText) {
                        mSearchQuery = newText;
                        refreshList();
                        return true;
                    }
                });
                sv.setOnCloseListener(() -> { mSearchQuery = null; refreshList(); return false; });
            }
        }

        /**
         * 代码的功能
         * 新建笔记 FAB
         */
        FloatingActionButton fab = findViewById(R.id.fab_add_note);
        if (fab != null) {
            fab.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_INSERT, NotePad.Notes.CONTENT_URI)));
        }

        /* If no data is given in the Intent that started this Activity, then this Activity
         * was started when the intent filter matched a MAIN action. We should use the default
         * provider URI.
         */
        // Gets the intent that started this Activity.
        Intent intent = getIntent();

        // If there is no data associated with the Intent, sets the data to the default URI, which
        // accesses a list of notes.
        if (intent.getData() == null) {
            intent.setData(NotePad.Notes.CONTENT_URI);
        }

        /*
         * Sets the callback for context menu activation for the ListView. The listener is set
         * to be this Activity. The effect is that context menus are enabled for items in the
         * ListView, and the context menu is handled by a method in NotesList.
         */
        // 移除长按上下文菜单，采用滑动操作替代

        /* Performs a managed query. The Activity handles closing and requerying the cursor
         * when needed.
         *
         * Please see the introductory note about performing provider operations on the UI thread.
         */
        /**
         * 代码的功能
         * 使用 ContentResolver.query 代替已废弃的 managedQuery；若返回为 null，提供空游标以避免闪退
         */
        Cursor cursor = queryNotes();

        /*
         * The following two arrays create a "map" between columns in the cursor and view IDs
         * for items in the ListView. Each element in the dataColumns array represents
         * a column name; each element in the viewID array represents the ID of a View.
         * The SimpleCursorAdapter maps them in ascending order to determine where each column
         * value will appear in the ListView.
         */

        // The names of the cursor columns to display in the view, initialized to the title column
        String[] dataColumns = { NotePad.Notes.COLUMN_NAME_TITLE, NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE } ;

        // The view IDs that will display the cursor columns, initialized to the TextView in
        // noteslist_item.xml
        int[] viewIDs = { R.id.item_title, R.id.item_time };

        // Creates the backing adapter for the ListView.
        NotesAdapter adapter = new NotesAdapter(
                this,
                R.layout.noteslist_item,
                cursor,
                dataColumns,
                viewIDs
        );

        // Sets the ListView's adapter to be the cursor adapter that was just created.
        setListAdapter(adapter);

        // 移除 ListView 级别的滑动，改为每个列表项自身处理展开/收起与点击
    }

    /**
     * 代码的功能
     * 刷新列表：根据搜索与分类条件重新查询并更新适配器
     */
    private void refreshList() {
        Cursor c = queryNotes();
        NotesAdapter adapter = (NotesAdapter) getListAdapter();
        adapter.changeCursor(c);
    }

    /**
     * 代码的功能
     * 执行查询，组合搜索与分类条件
     */
    private Cursor queryNotes() {
        Uri uri = NotePad.Notes.CONTENT_URI;
        String selection = null;
        java.util.ArrayList<String> args = new java.util.ArrayList<>();
        if (mCategoryId >= 0) {
            selection = appendWhere(selection, NotePad.Notes.COLUMN_NAME_CATEGORY_ID + " = ?");
            args.add(String.valueOf(mCategoryId));
        }
        if (mSearchQuery != null && mSearchQuery.length() > 0) {
            selection = appendWhere(selection, "(" + NotePad.Notes.COLUMN_NAME_TITLE + " LIKE ? OR " + NotePad.Notes.COLUMN_NAME_NOTE + " LIKE ?)");
            String like = "%" + mSearchQuery + "%";
            args.add(like);
            args.add(like);
        }
        Cursor cursor = getContentResolver().query(
                uri,
                PROJECTION,
                selection,
                args.isEmpty() ? null : args.toArray(new String[0]),
                NotePad.Notes.DEFAULT_SORT_ORDER
        );
        if (cursor == null) {
            cursor = new android.database.MatrixCursor(new String[]{
                    NotePad.Notes._ID,
                    NotePad.Notes.COLUMN_NAME_TITLE,
                    NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE,
                    NotePad.Notes.COLUMN_NAME_PINNED,
                    NotePad.Notes.COLUMN_NAME_CATEGORY_ID
            });
        }
        return cursor;
    }

    /** 追加 WHERE 子句 */
    private String appendWhere(String base, String clause) {
        if (base == null || base.length() == 0) return clause;
        return base + " AND " + clause;
    }

    /**
     * 代码的功能
     * 切换置顶状态
     */
    private void togglePinned(long id, int newValue) {
        Uri noteUri = ContentUris.withAppendedId(NotePad.Notes.CONTENT_URI, id);
        ContentValues values = new ContentValues();
        values.put(NotePad.Notes.COLUMN_NAME_PINNED, newValue);
        getContentResolver().update(noteUri, values, null, null);
        refreshList();
    }

    /**
     * 代码的功能
     * 格式化时间戳显示
     */
    private String formatTimestamp(long ts) {
        java.text.DateFormat df = android.text.format.DateFormat.getMediumDateFormat(this);
        java.text.DateFormat tf = android.text.format.DateFormat.getTimeFormat(this);
        return df.format(new java.util.Date(ts)) + " " + tf.format(new java.util.Date(ts));
    }

    /**
     * 代码的功能
     * 分类选择对话框（示例：全部、未分类）
     */
    private void showCategoryDialog() {
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> ids = new java.util.ArrayList<>();
        names.add("全部"); ids.add(-1);
        names.add("未分类"); ids.add(0);
        Cursor c = getContentResolver().query(NotePad.Categories.CONTENT_URI,
                new String[]{ NotePad.Categories._ID, NotePad.Categories.COLUMN_NAME_NAME },
                null, null, NotePad.Categories.COLUMN_NAME_NAME + " ASC");
        if (c != null) {
            for (c.moveToFirst(); !c.isAfterLast(); c.moveToNext()) {
                names.add(c.getString(c.getColumnIndex(NotePad.Categories.COLUMN_NAME_NAME)));
                ids.add(c.getInt(c.getColumnIndex(NotePad.Categories._ID)));
            }
            c.close();
        }
        names.add("新建分类..."); ids.add(Integer.MIN_VALUE);
        String[] items = names.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("选择分类")
                .setItems(items, (d, which) -> {
                    int sel = ids.get(which);
                    if (sel == Integer.MIN_VALUE) {
                        showCreateCategoryDialog();
                    } else {
                        mCategoryId = sel; refreshList();
                    }
                })
                .show();
    }

    /**
     * 代码的功能
     * 创建分类并选择颜色
     */
    private void showCreateCategoryDialog() {
        /**
         * 代码的功能
         * 新建分类：先输入分类名，再在RGB圆盘中选择颜色（带亮度滑条）
         */
        final View view = LayoutInflater.from(this).inflate(R.layout.dialog_new_category_color_wheel, null);
        final TextView etName = view.findViewById(R.id.input_category_name);
        final View preview = view.findViewById(R.id.color_preview);
        final com.example.android.notepad.ColorWheelView wheel = view.findViewById(R.id.color_wheel);
        final android.widget.SeekBar seek = view.findViewById(R.id.brightness_seek);

        final int[] chosen = new int[]{ 0xFF607D8B };
        wheel.setOnColorChangedListener(color -> { chosen[0] = color; preview.setBackgroundColor(color); });
        seek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int progress, boolean fromUser) {
                float v = Math.max(5, progress) / 100f; // 防止完全黑
                wheel.setBrightness(v);
                // 重新触发一次预览刷新（取当前选点颜色）
                preview.setBackgroundColor(wheel.getSelectedColor());
                chosen[0] = wheel.getSelectedColor();
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });

        new AlertDialog.Builder(this)
                .setTitle("新建分类")
                .setView(view)
                .setPositiveButton("确定", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.length() == 0) return;
                    ContentValues v = new ContentValues();
                    v.put(NotePad.Categories.COLUMN_NAME_NAME, name);
                    v.put(NotePad.Categories.COLUMN_NAME_COLOR, chosen[0]);
                    getContentResolver().insert(NotePad.Categories.CONTENT_URI, v);
                    refreshCategoriesCache();
                    refreshList();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 代码的功能
     * 加载分类缓存
     */
    private void refreshCategoriesCache() {
        mCategories.clear();
        Cursor c = getContentResolver().query(NotePad.Categories.CONTENT_URI,
                new String[]{ NotePad.Categories._ID, NotePad.Categories.COLUMN_NAME_NAME, NotePad.Categories.COLUMN_NAME_COLOR },
                null, null, null);
        if (c != null) {
            for (c.moveToFirst(); !c.isAfterLast(); c.moveToNext()) {
                CategoryMeta meta = new CategoryMeta();
                meta.name = c.getString(c.getColumnIndex(NotePad.Categories.COLUMN_NAME_NAME));
                meta.color = c.getInt(c.getColumnIndex(NotePad.Categories.COLUMN_NAME_COLOR));
                mCategories.put(c.getInt(c.getColumnIndex(NotePad.Categories._ID)), meta);
            }
            c.close();
        }
    }

    /**
     * 代码的功能
     * 自定义适配器：实现每行的滑动展开与操作点击
     */
    private class NotesAdapter extends SimpleCursorAdapter {
        private View mOpenContent;

        NotesAdapter(Context context, int layout, Cursor c, String[] from, int[] to) {
            super(context, layout, c, from, to);
        }

        @Override
        public void bindView(View view, Context context, Cursor c) {
            super.bindView(view, context, c);

            final View content = view.findViewById(R.id.item_content);
            final View actions = view.findViewById(R.id.item_actions);
            final TextView btnPin = (TextView) view.findViewById(R.id.item_action_pin);
            final View btnDel = view.findViewById(R.id.item_action_delete);
            final ImageView star = view.findViewById(R.id.item_star);
            final TextView timeView = view.findViewById(R.id.item_time);
            final TextView badge = view.findViewById(R.id.item_category_badge);

            // 数据绑定：时间戳、星标与分类标签
            long ts = c.getLong(COLUMN_INDEX_MODIFIED);
            timeView.setText(formatTimestamp(ts));
            int pinnedTmp = 0; try { pinnedTmp = c.getInt(COLUMN_INDEX_PINNED); } catch (Exception ignored) {}
            final int pinned = pinnedTmp;
            star.setImageResource(pinned == 1 ? android.R.drawable.btn_star_big_on : android.R.drawable.btn_star_big_off);
            btnPin.setText(pinned == 1 ? "取消置顶" : "置顶");
            int catId = 0; try { catId = c.getInt(COLUMN_INDEX_CATEGORY_ID); } catch (Exception ignored) {}
            if (catId == 0) {
                badge.setText("未分类");
                badge.setBackgroundColor(0xFF9E9E9E);
            } else {
                CategoryMeta meta = mCategories.get(catId);
                if (meta != null) {
                    badge.setText(meta.name);
                    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
                    d.setColor(meta.color);
                    d.setCornerRadius(12f);
                    badge.setBackground(d);
                } else {
                    badge.setText("?");
                    badge.setBackgroundColor(0xFF9E9E9E);
                }
            }

            final long id = c.getLong(c.getColumnIndex(NotePad.Notes._ID));

            btnPin.setOnClickListener(v -> {
                int newVal = pinned == 1 ? 0 : 1;
                star.setImageResource(newVal == 1 ? android.R.drawable.btn_star_big_on : android.R.drawable.btn_star_big_off);
                btnPin.setText(newVal == 1 ? "取消置顶" : "置顶");
                togglePinned(id, newVal);
                closeContent(content);
            });
            btnDel.setOnClickListener(v -> {
                Uri noteUri = ContentUris.withAppendedId(NotePad.Notes.CONTENT_URI, id);
                getContentResolver().delete(noteUri, null, null);
                refreshList();
                closeContent(content);
            });

            // 点击内容打开编辑页（仅当未展开时）
            content.setOnClickListener(v -> {
                if (content.getTranslationX() == 0f) {
                    Uri uri = ContentUris.withAppendedId(NotePad.Notes.CONTENT_URI, id);
                    startActivity(new Intent(Intent.ACTION_EDIT, uri));
                } else {
                    closeContent(content);
                }
            });

            // 每行滑动手势：左滑展开，右滑关闭
            content.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY, startTx;
                boolean swiping = false;
                @Override public boolean onTouch(View v, MotionEvent e) {
                    int actionsWidth = actions.getWidth();
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getX(); downY = e.getY(); startTx = content.getTranslationX();
                            // 关闭其他行
                            if (mOpenContent != null && mOpenContent != content) closeContent(mOpenContent);
                            break;
                        case MotionEvent.ACTION_MOVE:
                            float dx = e.getX() - downX;
                            float dy = e.getY() - downY;
                            if (Math.abs(dy) < 30 && (dx < -10 || (startTx < 0 && dx > 10))) {
                                swiping = true;
                                float tx = startTx + dx;
                                if (tx < -actionsWidth) tx = -actionsWidth;
                                if (tx > 0) tx = 0;
                                content.setTranslationX(tx);
                                return true;
                            }
                            break;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            if (swiping) {
                                float tx = content.getTranslationX();
                                if (tx < -actionsWidth * 0.5f) {
                                    openContent(content, actionsWidth);
                                } else {
                                    closeContent(content);
                                }
                                return true;
                            }
                            break;
                    }
                    return false;
                }
            });

            // 默认收起
            closeContent(content);
        }

        private void openContent(View content, int actionsWidth) {
            content.animate().translationX(-actionsWidth).setDuration(150).start();
            // 展开时隐藏星标与分类标签，避免覆盖在操作区上方
            ImageView starView = content.findViewById(R.id.item_star);
            TextView badgeView = content.findViewById(R.id.item_category_badge);
            if (starView != null) starView.animate().alpha(0f).setDuration(100).start();
            if (badgeView != null) badgeView.animate().alpha(0f).setDuration(100).start();
            mOpenContent = content;
        }

        private void closeContent(View content) {
            content.animate().translationX(0f).setDuration(150).start();
            // 收起时恢复星标与分类标签可见
            ImageView starView = content.findViewById(R.id.item_star);
            TextView badgeView = content.findViewById(R.id.item_category_badge);
            if (starView != null) starView.animate().alpha(1f).setDuration(100).start();
            if (badgeView != null) badgeView.animate().alpha(1f).setDuration(100).start();
            if (mOpenContent == content) mOpenContent = null;
        }
    }

    /**
     * Called when the user clicks the device's Menu button the first time for
     * this Activity. Android passes in a Menu object that is populated with items.
     *
     * Sets up a menu that provides the Insert option plus a list of alternative actions for
     * this Activity. Other applications that want to handle notes can "register" themselves in
     * Android by providing an intent filter that includes the category ALTERNATIVE and the
     * mimeTYpe NotePad.Notes.CONTENT_TYPE. If they do this, the code in onCreateOptionsMenu()
     * will add the Activity that contains the intent filter to its list of options. In effect,
     * the menu will offer the user other applications that can handle notes.
     * @param menu A Menu object, to which menu items should be added.
     * @return True, always. The menu should be displayed.
     */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate menu from XML resource
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.list_options_menu, menu);

        // Generate any additional actions that can be performed on the
        // overall list.  In a normal install, there are no additional
        // actions found here, but this allows other applications to extend
        // our menu with their own actions.
        Intent intent = new Intent(null, getIntent().getData());
        intent.addCategory(Intent.CATEGORY_ALTERNATIVE);
        menu.addIntentOptions(Menu.CATEGORY_ALTERNATIVE, 0, 0,
                new ComponentName(this, NotesList.class), null, intent, 0, null);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        super.onPrepareOptionsMenu(menu);

        // The paste menu item is enabled if there is data on the clipboard.
        ClipboardManager clipboard = (ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);


        MenuItem mPasteItem = menu.findItem(R.id.menu_paste);

        // If the clipboard contains an item, enables the Paste option on the menu.
        if (clipboard.hasPrimaryClip()) {
            mPasteItem.setEnabled(true);
        } else {
            // If the clipboard is empty, disables the menu's Paste option.
            mPasteItem.setEnabled(false);
        }

        // Gets the number of notes currently being displayed.
        final boolean haveItems = getListAdapter().getCount() > 0;

        // If there are any notes in the list (which implies that one of
        // them is selected), then we need to generate the actions that
        // can be performed on the current selection.  This will be a combination
        // of our own specific actions along with any extensions that can be
        // found.
        if (haveItems) {

            // This is the selected item.
            Uri uri = ContentUris.withAppendedId(getIntent().getData(), getSelectedItemId());

            // Creates an array of Intents with one element. This will be used to send an Intent
            // based on the selected menu item.
            Intent[] specifics = new Intent[1];

            // Sets the Intent in the array to be an EDIT action on the URI of the selected note.
            specifics[0] = new Intent(Intent.ACTION_EDIT, uri);

            // Creates an array of menu items with one element. This will contain the EDIT option.
            MenuItem[] items = new MenuItem[1];

            // Creates an Intent with no specific action, using the URI of the selected note.
            Intent intent = new Intent(null, uri);

            /* Adds the category ALTERNATIVE to the Intent, with the note ID URI as its
             * data. This prepares the Intent as a place to group alternative options in the
             * menu.
             */
            intent.addCategory(Intent.CATEGORY_ALTERNATIVE);

            /*
             * Add alternatives to the menu
             */
            menu.addIntentOptions(
                Menu.CATEGORY_ALTERNATIVE,  // Add the Intents as options in the alternatives group.
                Menu.NONE,                  // A unique item ID is not required.
                Menu.NONE,                  // The alternatives don't need to be in order.
                null,                       // The caller's name is not excluded from the group.
                specifics,                  // These specific options must appear first.
                intent,                     // These Intent objects map to the options in specifics.
                Menu.NONE,                  // No flags are required.
                items                       // The menu items generated from the specifics-to-
                                            // Intents mapping
            );
                // If the Edit menu item exists, adds shortcuts for it.
                if (items[0] != null) {

                    // Sets the Edit menu item shortcut to numeric "1", letter "e"
                    items[0].setShortcut('1', 'e');
                }
            } else {
                // If the list is empty, removes any existing alternative actions from the menu
                menu.removeGroup(Menu.CATEGORY_ALTERNATIVE);
            }

        // Displays the menu
        return true;
    }

    /**
     * This method is called when the user selects an option from the menu, but no item
     * in the list is selected. If the option was INSERT, then a new Intent is sent out with action
     * ACTION_INSERT. The data from the incoming Intent is put into the new Intent. In effect,
     * this triggers the NoteEditor activity in the NotePad application.
     *
     * If the item was not INSERT, then most likely it was an alternative option from another
     * application. The parent method is called to process the item.
     * @param item The menu item that was selected by the user
     * @return True, if the INSERT menu item was selected; otherwise, the result of calling
     * the parent method.
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.menu_add) {
            /*
             * Launches a new Activity using an Intent. The intent filter for the Activity
             * has to have action ACTION_INSERT. No category is set, so DEFAULT is assumed.
             * In effect, this starts the NoteEditor Activity in NotePad.
             */
            startActivity(new Intent(Intent.ACTION_INSERT, getIntent().getData()));
            return true;
        } else if (item.getItemId() == R.id.menu_paste) {
            /*
             * Launches a new Activity using an Intent. The intent filter for the Activity
             * has to have action ACTION_PASTE. No category is set, so DEFAULT is assumed.
             * In effect, this starts the NoteEditor Activity in NotePad.
             */
            startActivity(new Intent(Intent.ACTION_PASTE, getIntent().getData()));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /**
     * This method is called when the user context-clicks a note in the list. NotesList registers
     * itself as the handler for context menus in its ListView (this is done in onCreate()).
     *
     * The only available options are COPY and DELETE.
     *
     * Context-click is equivalent to long-press.
     *
     * @param menu A ContexMenu object to which items should be added.
     * @param view The View for which the context menu is being constructed.
     * @param menuInfo Data associated with view.
     * @throws ClassCastException
     */
    // 禁用长按上下文菜单（改用滑动操作）

    /**
     * This method is called when the user selects an item from the context menu
     * (see onCreateContextMenu()). The only menu items that are actually handled are DELETE and
     * COPY. Anything else is an alternative option, for which default handling should be done.
     *
     * @param item The selected menu item
     * @return True if the menu item was DELETE, and no default processing is need, otherwise false,
     * which triggers the default handling of the item.
     * @throws ClassCastException
     */
    // 禁用长按上下文菜单（改用滑动操作）

    /**
     * This method is called when the user clicks a note in the displayed list.
     *
     * This method handles incoming actions of either PICK (get data from the provider) or
     * GET_CONTENT (get or create data). If the incoming action is EDIT, this method sends a
     * new Intent to start NoteEditor.
     * @param l The ListView that contains the clicked item
     * @param v The View of the individual item
     * @param position The position of v in the displayed list
     * @param id The row ID of the clicked item
     */
    @Override
    protected void onListItemClick(ListView l, View v, int position, long id) {

        // Constructs a new URI from the incoming URI and the row ID
        Uri uri = ContentUris.withAppendedId(getIntent().getData(), id);

        // Gets the action from the incoming Intent
        String action = getIntent().getAction();

        // Handles requests for note data
        if (Intent.ACTION_PICK.equals(action) || Intent.ACTION_GET_CONTENT.equals(action)) {

            // Sets the result to return to the component that called this Activity. The
            // result contains the new URI
            setResult(RESULT_OK, new Intent().setData(uri));
        } else {

            // Sends out an Intent to start an Activity that can handle ACTION_EDIT. The
            // Intent's data is the note ID URI. The effect is to call NoteEdit.
            startActivity(new Intent(Intent.ACTION_EDIT, uri));
        }
    }
}
