/* ============================================================================
   RAQAMIYAT — CENTRAL FRONTEND INTERACTION CONTROLLER (v4.0)
   - Instant Live Search Autocomplete (Thumbnails + Prices + Keyboard Nav)
   - Scroll Reveal (prefers-reduced-motion aware)
   - Modal Escape Handling & Double-Submit Form Guard
   - Product Image Lightbox Zoom
   ============================================================================ */
(function () {
  "use strict";

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  /* 1. Instant Live Search Autocomplete */
  function initInstantSearch() {
    var forms = document.querySelectorAll(".rq-header-search-form");
    forms.forEach(function (form) {
      var input = form.querySelector('input[name="q"]');
      if (!input || input.dataset.rqSuggestBound === "1") return;
      input.dataset.rqSuggestBound = "1";
      input.setAttribute("autocomplete", "off");

      var container = form.parentElement;
      if (!container) return;
      if (getComputedStyle(container).position === "static") {
        container.style.position = "relative";
      }

      var panel = document.createElement("div");
      panel.className = "rq-search-suggest-panel";
      panel.setAttribute("role", "listbox");
      container.appendChild(panel);

      var timer = null;
      var activeIdx = -1;

      function closePanel() {
        panel.classList.remove("is-open");
        activeIdx = -1;
      }

      function renderResults(items, q) {
        if (!items || !items.length) {
          panel.innerHTML =
            '<div style="padding:1.15rem;text-align:center;color:var(--rq-text-muted);font-size:0.86rem;">لا توجد نتائج مطابقة لـ «' +
            escapeHtml(q) +
            "»</div>";
          panel.classList.add("is-open");
          return;
        }
        var html = items
          .map(function (it) {
            var imgHtml = it.image
              ? '<img src="' + escapeHtml(it.image) + '" alt="' + escapeHtml(it.name) + '" loading="lazy">'
              : '<i class="fas fa-laptop" style="color:var(--rq-text-muted);"></i>';
            var stockBadge = it.is_out_of_stock
              ? ' <span style="color:var(--rq-danger);font-size:0.7rem;font-weight:700;">• نفذت الكمية</span>'
              : "";
            return (
              '<a href="' +
              escapeHtml(it.url) +
              '" class="rq-suggest-item" role="option">' +
              '<div class="rq-suggest-thumb">' +
              imgHtml +
              "</div>" +
              '<div class="rq-suggest-meta">' +
              '<span class="rq-suggest-name">' +
              escapeHtml(it.name) +
              "</span>" +
              '<span class="rq-suggest-cat">' +
              escapeHtml(it.category || "متجر رقميات") +
              stockBadge +
              "</span>" +
              "</div>" +
              '<span class="rq-suggest-price tabular-nums">' +
              escapeHtml(it.price_display || "") +
              "</span>" +
              "</a>"
            );
          })
          .join("");
        html +=
          '<a href="/catalog/?q=' +
          encodeURIComponent(q) +
          '" class="rq-suggest-item" style="justify-content:center;color:var(--rq-primary-light);font-weight:700;font-size:0.84rem;">عرض جميع النتائج لـ «' +
          escapeHtml(q) +
          "»</a>";
        panel.innerHTML = html;
        panel.classList.add("is-open");
        activeIdx = -1;
      }

      input.addEventListener("input", function () {
        var q = (input.value || "").trim();
        clearTimeout(timer);
        if (q.length < 2) {
          closePanel();
          return;
        }
        timer = setTimeout(function () {
          fetch("/api/site/search-suggest/?q=" + encodeURIComponent(q), {
            headers: { Accept: "application/json" },
            credentials: "same-origin",
          })
            .then(function (r) {
              return r.ok ? r.json() : null;
            })
            .then(function (data) {
              if (data && Array.isArray(data.results)) {
                renderResults(data.results, q);
              }
            })
            .catch(function () {});
        }, 220);
      });

      input.addEventListener("keydown", function (e) {
        if (!panel.classList.contains("is-open")) return;
        var items = panel.querySelectorAll(".rq-suggest-item");
        if (e.key === "Escape") {
          closePanel();
        } else if (e.key === "ArrowDown" && items.length) {
          e.preventDefault();
          activeIdx = (activeIdx + 1) % items.length;
          items.forEach(function (el, i) {
            el.classList.toggle("is-focused", i === activeIdx);
          });
        } else if (e.key === "ArrowUp" && items.length) {
          e.preventDefault();
          activeIdx = (activeIdx - 1 + items.length) % items.length;
          items.forEach(function (el, i) {
            el.classList.toggle("is-focused", i === activeIdx);
          });
        } else if (e.key === "Enter" && activeIdx >= 0 && items[activeIdx]) {
          e.preventDefault();
          window.location.href = items[activeIdx].getAttribute("href");
        }
      });

      document.addEventListener("click", function (ev) {
        if (!container.contains(ev.target)) closePanel();
      });
    });
  }

  /* 2. Scroll Reveal (prefers-reduced-motion aware) */
  function initScrollReveal() {
    var nodes = document.querySelectorAll(".rq-reveal");
    if (!nodes.length) return;
    if (
      window.matchMedia("(prefers-reduced-motion: reduce)").matches ||
      !("IntersectionObserver" in window)
    ) {
      nodes.forEach(function (n) {
        n.classList.add("is-visible");
      });
      return;
    }
    var io = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (entry.isIntersecting) {
            entry.target.classList.add("is-visible");
            io.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.08, rootMargin: "0px 0px -30px 0px" }
    );
    nodes.forEach(function (n) {
      io.observe(n);
    });
  }

  /* 3. Global Escape Key for Drawers & Modals + Double-Submit Prevention */
  function initGlobalGuards() {
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape") {
        if (typeof window.toggleCartDrawer === "function") window.toggleCartDrawer(false);
        if (typeof window.toggleMobileMenu === "function") window.toggleMobileMenu(false);
        if (typeof window.dismissLocationModal === "function") window.dismissLocationModal();
        var lb = document.getElementById("rq-lightbox-modal");
        if (lb) lb.classList.remove("is-open");
      }
    });

    // Prevent accidental double-submits on checkout/deposit/auth POST forms
    document.addEventListener("submit", function (e) {
      var form = e.target;
      if (!form || (form.method || "").toLowerCase() !== "post") return;
      if (form.dataset.rqAllowResubmit === "1") return;
      if (form.dataset.rqSubmitting === "1") {
        e.preventDefault();
        return;
      }
      form.dataset.rqSubmitting = "1";
      var btn = form.querySelector('button[type="submit"]:not([disabled])');
      if (btn) {
        btn.style.opacity = "0.75";
      }
      setTimeout(function () {
        form.dataset.rqSubmitting = "0";
        if (btn) btn.style.opacity = "";
      }, 6000);
    });
  }

  /* 4. Product Image Lightbox Zoom */
  function initProductLightbox() {
    var mainImgs = document.querySelectorAll(
      ".rq-pd-main-img img, .rq-product-main-image img, [data-rq-zoomable]"
    );
    if (!mainImgs.length) return;
    var modal = document.getElementById("rq-lightbox-modal");
    if (!modal) {
      modal = document.createElement("div");
      modal.id = "rq-lightbox-modal";
      modal.className = "rq-lightbox-modal";
      modal.innerHTML =
        '<button type="button" aria-label="إغلاق" style="position:absolute;top:1.25rem;left:1.25rem;width:44px;height:44px;border-radius:999px;border:none;background:rgba(255,255,255,0.16);color:#fff;font-size:1.3rem;cursor:pointer;">&times;</button><img alt="تكبير صورة المنتج">';
      modal.addEventListener("click", function (ev) {
        if (ev.target === modal || ev.target.tagName === "BUTTON") {
          modal.classList.remove("is-open");
        }
      });
      document.body.appendChild(modal);
    }
    var modalImg = modal.querySelector("img");
    mainImgs.forEach(function (img) {
      img.style.cursor = "zoom-in";
      img.addEventListener("click", function () {
        if (img.src) {
          modalImg.src = img.src;
          modal.classList.add("is-open");
        }
      });
    });
  }

  document.addEventListener("DOMContentLoaded", function () {
    initInstantSearch();
    initScrollReveal();
    initGlobalGuards();
    initProductLightbox();
  });
})();
