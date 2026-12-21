import json
import threading
import tkinter as tk
from tkinter import ttk, messagebox
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

DEFAULT_URL = "https://chatly-guardian-production.up.railway.app"

class GuardianApp(tk.Tk):
    def __init__(self):
        super().__init__()
        self.title("Chatly Guardian • Control Center")
        self.geometry("900x700")
        self.minsize(760, 600)
        self.configure(bg="#10131a")
        self.token = tk.StringVar()
        self.base_url = tk.StringVar(value=DEFAULT_URL)
        self.status = tk.StringVar(value="Не подключено")
        self.message = tk.StringVar(value="Введи ключ доступа и проверь подключение.")
        self.monitoring = None
        self.alerts = []
        self.cleared = set()
        self._style()
        self._build()

    def _style(self):
        st=ttk.Style(self); st.theme_use("clam")
        st.configure(".", background="#10131a", foreground="#f2f4fa", fieldbackground="#252b38", font=("Segoe UI", 10))
        st.configure("TFrame", background="#10131a")
        st.configure("Panel.TFrame", background="#1b202b")
        st.configure("TLabel", background="#10131a", foreground="#f2f4fa")
        st.configure("Muted.TLabel", foreground="#aab2c2")
        st.configure("Title.TLabel", font=("Segoe UI Semibold", 20))
        st.configure("TButton", background="#b7c7ff", foreground="#18213a", padding=9, borderwidth=0)
        st.map("TButton", background=[("disabled","#555d6d"),("active","#d1dcff")])
        st.configure("Treeview", background="#1b202b", fieldbackground="#1b202b", foreground="#f2f4fa", rowheight=30)
        st.configure("Treeview.Heading", background="#252b38", foreground="#f2f4fa")

    def _build(self):
        root=ttk.Frame(self, padding=20); root.pack(fill="both", expand=True)
        ttk.Label(root,text="Chatly Guardian",style="Title.TLabel").pack(anchor="w")
        ttk.Label(root,text="WINDOWS CONTROL CENTER",style="Muted.TLabel").pack(anchor="w",pady=(0,16))
        conn=ttk.Frame(root,style="Panel.TFrame",padding=14); conn.pack(fill="x")
        ttk.Label(conn,text="Адрес сервиса Railway").grid(row=0,column=0,sticky="w")
        ttk.Entry(conn,textvariable=self.base_url,width=70).grid(row=1,column=0,sticky="ew",padx=(0,10),pady=6)
        ttk.Label(conn,text="Ключ доступа").grid(row=2,column=0,sticky="w")
        ttk.Entry(conn,textvariable=self.token,show="•",width=70).grid(row=3,column=0,sticky="ew",padx=(0,10),pady=6)
        ttk.Button(conn,text="Проверить подключение",command=self.check_status).grid(row=1,column=1,rowspan=3,sticky="ns")
        conn.columnconfigure(0,weight=1)
        status=ttk.Frame(root,style="Panel.TFrame",padding=14); status.pack(fill="x",pady=12)
        ttk.Label(status,text="СОСТОЯНИЕ GUARDIAN",style="Muted.TLabel").pack(anchor="w")
        ttk.Label(status,textvariable=self.status,style="Title.TLabel").pack(anchor="w",pady=4)
        actions=ttk.Frame(root,style="Panel.TFrame",padding=14); actions.pack(fill="x")
        ttk.Label(actions,text="УПРАВЛЕНИЕ",style="Muted.TLabel").grid(row=0,column=0,columnspan=4,sticky="w",pady=(0,8))
        for i,(label,fn) in enumerate([
            ("Включить бота",self.reconnect),("Выключить сейчас",self.shutdown),
            ("Наблюдение: ВКЛ",lambda:self.set_monitoring(True)),("Наблюдение: ВЫКЛ",lambda:self.set_monitoring(False)),
            ("Пауза 5 мин",lambda:self.pause(5)),("Пауза 10 мин",lambda:self.pause(10)),
            ("Пауза 30 мин",lambda:self.pause(30)),("Пауза 60 мин",lambda:self.pause(60)),
        ]):
            ttk.Button(actions,text=label,command=fn).grid(row=1+i//4,column=i%4,sticky="ew",padx=4,pady=4)
        for i in range(4): actions.columnconfigure(i,weight=1)
        bar=ttk.Frame(root); bar.pack(fill="both",expand=True,pady=12)
        ttk.Label(bar,text="ОПОВЕЩЕНИЯ",style="Muted.TLabel").pack(anchor="w")
        self.listbox=tk.Listbox(bar,bg="#1b202b",fg="#f2f4fa",selectbackground="#46577e",borderwidth=0,
                                font=("Segoe UI",10),height=10, activestyle="none")
        self.listbox.pack(fill="both",expand=True,pady=6)
        row=ttk.Frame(bar); row.pack(fill="x")
        ttk.Button(row,text="Обновить",command=self.load_alerts).pack(side="left",padx=(0,6))
        ttk.Button(row,text="Принять",command=lambda:self.decide("accept")).pack(side="left",padx=6)
        ttk.Button(row,text="Отклонить",command=lambda:self.decide("reject")).pack(side="left",padx=6)
        ttk.Button(row,text="Очистить список",command=self.clear_alerts).pack(side="right")
        ttk.Label(root,textvariable=self.message,style="Muted.TLabel").pack(anchor="w",pady=(4,0))

    def api(self,path,method="GET",body=None):
        token=self.token.get().strip()
        if not token: raise ValueError("Сначала введи ключ доступа.")
        base=self.base_url.get().strip().rstrip("/")
        if not base.startswith("https://"): raise ValueError("Разрешён только HTTPS-адрес.")
        data=json.dumps(body).encode() if body is not None else None
        req=Request(base+path,data=data,method=method,headers={"Authorization":"Bearer "+token,"Content-Type":"application/json"})
        try:
            with urlopen(req,timeout=12) as res: raw=res.read().decode()
        except HTTPError as e:
            detail=e.read().decode(errors="replace")
            raise RuntimeError(f"HTTP {e.code}: {detail[:500]}")
        except (URLError,TimeoutError) as e: raise RuntimeError(f"Не удалось связаться с Railway: {e}")
        return json.loads(raw) if raw else {}

    def run(self,fn,success):
        self.message.set("Выполняю запрос…")
        def task():
            try:
                result=fn()
                self.after(0,lambda:(self.message.set(success), result if result is None else None))
            except Exception as e: self.after(0,lambda:self.message.set(str(e)))
        threading.Thread(target=task,daemon=True).start()

    def check_status(self):
        def work():
            d=self.api("/api/control/status")
            self.after(0,lambda:self.status.set("Minecraft: "+str(d.get("state","unknown"))+
                (" • наблюдение включено" if d.get("monitoring") else " • наблюдение выключено")))
            self.after(0,lambda:self.message.set("Статус обновлён."))
        self.run(work,"Статус обновлён.")

    def reconnect(self):
        def work():
            self.api("/api/control/reconnect","POST",{})
            self.after(0,lambda:self.message.set("Запрос на подключение Guardian отправлен."))
        self.run(work,"Запрос отправлен.")

    def shutdown(self):
        if not messagebox.askyesno("Выключить Guardian?","Бот отключится от Minecraft. Продолжить?"): return
        self.run(lambda:self.api("/api/control/shutdown-now","POST",{}),"Guardian выключен.")

    def set_monitoring(self,enabled):
        def work():
            d=self.api("/api/control/monitoring","POST",{"enabled":enabled})
            self.after(0,lambda:self.status.set("Наблюдение "+("включено" if d.get("monitoring") else "выключено")))
        self.run(work,"Настройка наблюдения обновлена.")

    def pause(self,minutes):
        self.run(lambda:self.api("/api/control/shutdown","POST",{"minutes":minutes}),f"Пауза на {minutes} мин. Запрос отправлен.")

    def load_alerts(self):
        def work():
            d=self.api("/api/control/alerts")
            self.alerts=[a for a in d.get("alerts",[]) if str(a.get("id",a)) not in self.cleared]
            def render():
                self.listbox.delete(0,"end")
                for a in self.alerts:
                    self.listbox.insert("end",f"[{a.get('decision','pending')}] {a.get('title','Событие')} — {a.get('details','')}")
                self.message.set(f"Оповещений: {len(self.alerts)}")
            self.after(0,render)
        self.run(work,"Оповещения обновлены.")

    def decide(self,decision):
        sel=self.listbox.curselection()
        if not sel: self.message.set("Сначала выбери оповещение."); return
        alert=self.alerts[sel[0]]
        def work():
            self.api("/api/control/alerts/decision","POST",{"id":alert.get("id"),"decision":decision})
            self.after(0,self.load_alerts)
        self.run(work,"Решение отправлено.")

    def clear_alerts(self):
        self.cleared.update(str(a.get("id",a)) for a in self.alerts)
        self.alerts=[]; self.listbox.delete(0,"end")
        self.message.set("Список очищен только в этом окне.")

if __name__=="__main__":
    GuardianApp().mainloop()
