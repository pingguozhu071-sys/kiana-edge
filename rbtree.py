"""手撕红黑树 —— CLRS 经典实现，带哨兵 NIL、旋转、插入/删除修复与自检。"""


class RBNode:
    __slots__ = ("key", "color", "left", "right", "parent")
    RED = True
    BLACK = False

    def __init__(self, key, color=RED):
        self.key = key
        self.color = color
        self.left = self.right = self.parent = None


class RBTree:
    def __init__(self):
        self.NIL = RBNode(None, RBNode.BLACK)  # 共享黑色哨兵
        self.root = self.NIL

    # ---------------- 旋转 ----------------
    def _left_rotate(self, x):
        y = x.right
        x.right = y.left
        if y.left is not self.NIL:
            y.left.parent = x
        y.parent = x.parent
        if x.parent is self.NIL:
            self.root = y
        elif x is x.parent.left:
            x.parent.left = y
        else:
            x.parent.right = y
        y.left = x
        x.parent = y

    def _right_rotate(self, y):
        x = y.left
        y.left = x.right
        if x.right is not self.NIL:
            x.right.parent = y
        x.parent = y.parent
        if y.parent is self.NIL:
            self.root = x
        elif y is y.parent.right:
            y.parent.right = x
        else:
            y.parent.left = x
        x.right = y
        y.parent = x

    # ---------------- 插入 ----------------
    def insert(self, key):
        z = RBNode(key, RBNode.RED)
        z.left = z.right = self.NIL

        y = self.NIL
        x = self.root
        while x is not self.NIL:
            y = x
            x = x.left if z.key < x.key else x.right

        z.parent = y
        if y is self.NIL:
            self.root = z
        elif z.key < y.key:
            y.left = z
        else:
            y.right = z

        self._insert_fixup(z)

    def _insert_fixup(self, z):
        while z.parent.color is RBNode.RED:
            if z.parent is z.parent.parent.left:
                uncle = z.parent.parent.right
                if uncle.color is RBNode.RED:           # case 1：叔叔红
                    z.parent.color = RBNode.BLACK
                    uncle.color = RBNode.BLACK
                    z.parent.parent.color = RBNode.RED
                    z = z.parent.parent
                else:
                    if z is z.parent.right:             # case 2：三角变直线
                        z = z.parent
                        self._left_rotate(z)
                    z.parent.color = RBNode.BLACK       # case 3：变色 + 右旋
                    z.parent.parent.color = RBNode.RED
                    self._right_rotate(z.parent.parent)
            else:                                       # 镜像
                uncle = z.parent.parent.left
                if uncle.color is RBNode.RED:
                    z.parent.color = RBNode.BLACK
                    uncle.color = RBNode.BLACK
                    z.parent.parent.color = RBNode.RED
                    z = z.parent.parent
                else:
                    if z is z.parent.left:
                        z = z.parent
                        self._right_rotate(z)
                    z.parent.color = RBNode.BLACK
                    z.parent.parent.color = RBNode.RED
                    self._left_rotate(z.parent.parent)
        self.root.color = RBNode.BLACK

    # ---------------- 删除 ----------------
    def _transplant(self, u, v):
        if u.parent is self.NIL:
            self.root = v
        elif u is u.parent.left:
            u.parent.left = v
        else:
            u.parent.right = v
        v.parent = u.parent

    def _minimum(self, x):
        while x.left is not self.NIL:
            x = x.left
        return x

    def delete(self, key):
        z = self._search(self.root, key)
        if z is self.NIL:
            return False

        y = z
        y_orig_color = y.color
        if z.left is self.NIL:
            x = z.right
            self._transplant(z, z.right)
        elif z.right is self.NIL:
            x = z.left
            self._transplant(z, z.left)
        else:
            y = self._minimum(z.right)
            y_orig_color = y.color
            x = y.right
            if y.parent is z:
                x.parent = y
            else:
                self._transplant(y, y.right)
                y.right = z.right
                y.right.parent = y
            self._transplant(z, y)
            y.left = z.left
            y.left.parent = y
            y.color = z.color

        if y_orig_color is RBNode.BLACK:
            self._delete_fixup(x)
        return True

    def _delete_fixup(self, x):
        while x is not self.root and x.color is RBNode.BLACK:
            if x is x.parent.left:
                w = x.parent.right                       # 兄弟
                if w.color is RBNode.RED:                # case 1
                    w.color = RBNode.BLACK
                    x.parent.color = RBNode.RED
                    self._left_rotate(x.parent)
                    w = x.parent.right
                if w.left.color is RBNode.BLACK and w.right.color is RBNode.BLACK:  # case 2
                    w.color = RBNode.RED
                    x = x.parent
                else:
                    if w.right.color is RBNode.BLACK:    # case 3
                        w.left.color = RBNode.BLACK
                        w.color = RBNode.RED
                        self._right_rotate(w)
                        w = x.parent.right
                    w.color = x.parent.color             # case 4
                    x.parent.color = RBNode.BLACK
                    w.right.color = RBNode.BLACK
                    self._left_rotate(x.parent)
                    x = self.root
            else:                                        # 镜像
                w = x.parent.left
                if w.color is RBNode.RED:
                    w.color = RBNode.BLACK
                    x.parent.color = RBNode.RED
                    self._right_rotate(x.parent)
                    w = x.parent.left
                if w.right.color is RBNode.BLACK and w.left.color is RBNode.BLACK:
                    w.color = RBNode.RED
                    x = x.parent
                else:
                    if w.left.color is RBNode.BLACK:
                        w.right.color = RBNode.BLACK
                        w.color = RBNode.RED
                        self._left_rotate(w)
                        w = x.parent.left
                    w.color = x.parent.color
                    x.parent.color = RBNode.BLACK
                    w.left.color = RBNode.BLACK
                    self._right_rotate(x.parent)
                    x = self.root
        x.color = RBNode.BLACK

    # ---------------- 查询 / 验证 ----------------
    def _search(self, x, key):
        while x is not self.NIL and x.key != key:
            x = x.left if key < x.key else x.right
        return x

    def contains(self, key):
        return self._search(self.root, key) is not self.NIL

    def inorder(self):
        out = []

        def walk(x):
            if x is self.NIL:
                return
            walk(x.left)
            out.append((x.key, "R" if x.color else "B"))
            walk(x.right)

        walk(self.root)
        return out

    def _black_height(self, x):
        if x is self.NIL:
            return 1
        if x.color is RBNode.RED:
            assert x.left.color is RBNode.BLACK and x.right.color is RBNode.BLACK, \
                "性质4违反：红节点的孩子必须是黑"
        lh = self._black_height(x.left)
        rh = self._black_height(x.right)
        assert lh == rh, "性质5违反：黑高不一致"
        return lh + (0 if x.color is RBNode.RED else 1)

    def verify(self):
        assert self.root.color is RBNode.BLACK, "性质2违反：根必须是黑"
        self._black_height(self.root)


if __name__ == "__main__":
    import random

    t = RBTree()
    keys = list(range(1, 21))
    random.shuffle(keys)
    print("插入顺序:", keys)
    for k in keys:
        t.insert(k)
        t.verify()
    print("中序遍历:", t.inorder())
    print("黑高检查通过 ✅")

    # 删一半，每删一次都自检
    random.shuffle(keys)
    for k in keys[:10]:
        ok = t.delete(k)
        t.verify()
        assert ok and not t.contains(k)
    print("删除后剩余:", t.inorder())
    print("全部用例通过 🎉")
